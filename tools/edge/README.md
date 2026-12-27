# 墨舟在线朗读

调试版和正式版共用 app/src/main/assets/edge-arm64.zip。首次使用会在应用私有代码缓存中解包，手机不需要另装 Python、Edge 或外部服务器。仅支持 Android 7.0 以上的 ARM64 进程。服务由第三方客户端 edge-tts 访问，接口可能失效。选择后会发送朗读片段，试听只发送示例句。原系统和 HTTP 引擎独立可选。

## 维护和重建

1. 在独立工作目录下载 [CPython 3.14.2 Android ARM64](https://www.python.org/ftp/python/3.14.2/python-3.14.2-aarch64-linux-android.tar.gz)，校验 SHA-256 为 d842ed92a662e41f8008ad2ec6b0cb36e5872c64f073f5abfce7f8279a1c761c。将 prefix/lib 解到 voice83/prefix/lib。打包只用真实库文件，无需符号链接。
2. 使用 Windows Python 3.13 运行 python -m pip install --target edge-probe-lib -r <本目录>/requirements.txt。pack.py 排除了 Windows 二进制扩展，使用纯 Python 实现。包内保留 CPython 的 LICENSE.txt 和依赖的 dist-info/licenses，包括 [edge-tts](https://github.com/rany2/edge-tts) 的许可证和可修改 Python 源码。
3. 用 Android NDK 的 aarch64-linux-android24-clang 编译本目录 voice.c，或使用 Zig 0.14.1 的 zig cc -target aarch64-linux-android，提供 Android JNI 头文件。编译参数为 -O2 -fPIC -shared -Wl,-z,max-page-size=16384 voice.c voice83/prefix/lib/libpython3.14.so -o libinkvoice.so。将输出放在工作目录。
4. 执行 python <本目录>/pack.py <工作目录>，在 EdgeSpeech.kt 更新缓存版本，重新构建。禁止将联网下载的脚本放入运行目录。
5. 在已安装调试版的设备上执行 adb shell am instrument -w io.legado.app.glass.debug/io.legado.app.EdgeVoiceCheck。会短暂播放双人示例。六种音色均有时长、Media3 进度到达末尾且返回 -1 表示通过。
