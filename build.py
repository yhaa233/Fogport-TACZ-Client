from pathlib import Path
import subprocess, zipfile, tempfile, shutil, os

root = Path(__file__).resolve().parent
dist = root / "dist"
dist.mkdir(exist_ok=True)

cache = Path.home() / ".gradle" / "caches"
mc_jar = next(cache.rglob("minecraft-merged-deobf-26.3*.jar"))
fapi_jar = next(cache.rglob("fabric-api-0.170.0+26.3*.jar"))
loader_jar = next(cache.rglob("fabric-loader-0.20.1.jar"))
mixin_jar = next(cache.rglob("sponge-mixin-*.jar"))
extra_patterns = [
    "joml-1.10.*.jar", "netty-buffer-4.*.jar", "netty-common-4.*.jar",
    "datafixerupper-*.jar", "brigadier-*.jar", "fastutil-*.jar",
    "guava-*.jar", "slf4j-api-*.jar", "jspecify-*.jar",
]
extra_jars = []
for pat in extra_patterns:
    found = [p for p in (cache / "modules-2/files-2.1").rglob(pat) if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if found:
        extra_jars.append(str(sorted(found)[-1]))
glfw_jar = Path(os.environ.get("APPDATA", "")) / ".minecraft/libraries/org/lwjgl/lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3.jar"

jdk_javac = shutil.which("javac")
assert jdk_javac, "javac not found in PATH"

with tempfile.TemporaryDirectory() as tmpdir:
    tmp = Path(tmpdir)
    libs = tmp / "libs"
    libs.mkdir()
    subjars = []
    with zipfile.ZipFile(fapi_jar) as z:
        for n in z.namelist():
            if n.startswith("META-INF/jars/") and n.endswith(".jar"):
                out = libs / Path(n).name
                out.write_bytes(z.read(n))
                subjars.append(str(out))

    cp = os.pathsep.join([str(mc_jar), str(loader_jar), str(mixin_jar), str(glfw_jar)] + extra_jars + subjars)
    classes = tmp / "classes"
    classes.mkdir()
    java_files = sorted(str(p) for p in (root / "src/main/java").rglob("*.java"))
    cmd = [jdk_javac, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes)] + java_files
    subprocess.run(cmd, check=True)

    jar_path = dist / "fogport-tacz-client-2.3.0+mc26.3.jar"
    with zipfile.ZipFile(jar_path, "w", zipfile.ZIP_DEFLATED) as z:
        for p in sorted(classes.rglob("*.class")):
            z.write(p, p.relative_to(classes))
        res = root / "src/main/resources"
        for p in sorted(res.rglob("*")):
            if p.is_file():
                z.write(p, p.relative_to(res))
    print("BUILD OK:", jar_path, jar_path.stat().st_size, "bytes")
