"""Only the selected segment leaves the device. Do not log text or service URLs."""
import asyncio
import json
import edge_tts


async def speak(text, voice, rate):
    audio = bytearray()
    client = edge_tts.Communicate(text, "zh-CN-" + voice + "Neural", rate=f"{rate:+d}%")
    async for chunk in client.stream():
        if chunk["type"] == "audio":
            audio.extend(chunk["data"])
    return bytes(audio)


def render(request):
    try:
        return asyncio.run(asyncio.wait_for(speak(*json.loads(request)), timeout=16))
    except Exception as error:
        return ("!" + type(error).__name__).encode("ascii", "replace")
