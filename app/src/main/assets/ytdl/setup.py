import sys, os, urllib.request

# Argument 1: Native Library Directory or channel
# Argument 2: Channel ("stable" or "nightly") if provided
channel = "stable"
if len(sys.argv) > 2:
    channel = sys.argv[2].lower()
elif len(sys.argv) > 1 and sys.argv[1].lower() in ("nightly", "stable", "master"):
    channel = sys.argv[1].lower()

# scriptdest is the path for a legacy wrapper if needed
scriptdest = "../youtube-dl.sh"
name = "yt-dlp"
if channel == "nightly":
    url = "https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/latest/download/yt-dlp"
elif channel == "master":
    url = "https://github.com/yt-dlp/yt-dlp-master-builds/releases/latest/download/yt-dlp"
else:
    url = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"

# Clean up old files first
for path in (scriptdest, "youtube-dl", name):
    try:
        if os.path.exists(path): os.unlink(path)
    except:
        pass

print("Downloading {} channel from '{}' to '{}'...".format(channel, url, name))
try:
    # Use a real browser user-agent and 30s timeout
    import socket
    socket.setdefaulttimeout(30.0)
    opener = urllib.request.build_opener()
    opener.addheaders = [('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36')]
    urllib.request.install_opener(opener)
    
    urllib.request.urlretrieve(url, name)
    print("Download successful.")
except Exception as e:
    print("Download failed: " + str(e))
    sys.exit(1)

# Ensure executable bit is NOT set on the data directory script 
# to avoid SELinux denials on Android 10+. 
# We run it via the native libytdl.so -> libpython.so bridge instead.
try:
    os.chmod(name, 0o600)
except:
    pass

# Create a .sh wrapper as a reference
try:
    with open(scriptdest, "w") as f:
        ytdl_dir = os.getcwd()
        cacert = os.path.abspath(os.path.join(ytdl_dir, "../cacert.pem"))

        f.write("#!/system/bin/sh\n")
        f.write("NATIVE_LIB_DIR=\"{}\"\n".format(native_lib_dir))
        f.write("export PYTHONHOME=\"{}\"\n".format(ytdl_dir))
        f.write("export PYTHONPATH=\"{}/python313.zip\"\n".format(ytdl_dir))
        f.write("export SSL_CERT_FILE=\"{}\"\n".format(cacert))
        f.write("export LD_LIBRARY_PATH=\"$NATIVE_LIB_DIR\"\n")
        f.write("exec \"$NATIVE_LIB_DIR/libytdl.so\" \"$@\"\n")

    os.chmod(scriptdest, 0o700)
    print("Created reference wrapper at {}".format(scriptdest))
except:
    print("Warning: Could not create wrapper")
