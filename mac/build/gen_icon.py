from PIL import Image
import os

SRC = "/home/user/Doubao/chats/819209458539266/bletool/res/mipmap-xxxhdpi/ic_launcher.png"
OUT = "/home/user/Doubao/chats/819209458539266/usbtmac/build/Resources/AppIcon.icns"

os.makedirs(os.path.dirname(OUT), exist_ok=True)
im = Image.open(SRC).convert("RGBA")
master = im.resize((1024, 1024), Image.LANCZOS)
master.save(OUT, icns_sizes=[16, 32, 48, 128, 256, 512, 1024])
print("saved", OUT, os.path.getsize(OUT))
