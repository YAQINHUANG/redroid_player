import json
import os
import pathlib
import site
import sys
import mesonbuild
from mesonbuild.mesonmain import main
print("STAGE0C_MESON_RUNTIME=" + json.dumps({"entrypoint": str(pathlib.Path(__file__).resolve()), "mesonModule": str(pathlib.Path(mesonbuild.__file__).resolve()), "pythonDontWriteBytecode": sys.dont_write_bytecode, "pythonNoUserSite": not site.ENABLE_USER_SITE, "pythonPath": os.environ.get("PYTHONPATH"), "pythonPathExpected": os.environ.get("STAGE0C_MESON_SITE_PACKAGES")}, sort_keys=True))
sys.exit(main())
