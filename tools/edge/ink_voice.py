"""Only the selected segment leaves the device. Do not log text or service URLs."""
import asyncio
import json
import threading
import edge_tts


async def speak(text, voice, rate):
    audio = bytearray()
    client = edge_tts.Communicate(text, "zh-CN-" + voice + "Neural", rate=f"{rate:+d}%")
    async for chunk in client.stream():
        if chunk["type"] == "audio":
            audio.extend(chunk["data"])
    return bytes(audio)


# The JNI owner remains a single thread. A single event loop multiplexes I/O
# while Kotlin limits outstanding requests and reassembles audio in text order.
loop = asyncio.new_event_loop()
threading.Thread(target=loop.run_forever, name="InkVoiceNetwork", daemon=True).start()
jobs = {}


def render(request):
    try:
        action, ticket, *args = json.loads(request)
        if action == "start":
            task = asyncio.wait_for(speak(*args), timeout=16)
            jobs[ticket] = asyncio.run_coroutine_threadsafe(task, loop)
            return b"+"
        if action == "cancel":
            job = jobs.pop(ticket, None)
            if job:
                job.cancel()
            return b"+"
        job = jobs[ticket]
        if not job.done():
            return b"+"
        return jobs.pop(ticket).result()
    except Exception as error:
        return ("!" + type(error).__name__).encode("ascii", "replace")
