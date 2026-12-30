"""Read the supported declarations as data. Never load a remote project as code."""

import json
import re
import tomllib
from xml.etree import ElementTree


CATALOG = "gradle/libs.versions.toml"
APP_BUILD = "ComposeN-Zik/build.gradle.kts"
APP_MANIFEST = "ComposeN-Zik/src/androidMain/AndroidManifest.xml"
LIBRARY_MANIFEST = "src/main/AndroidManifest.xml"
MODULES = {"betterlyrics": "Better-Lyrics", "discordrpc": "DiscordRPC", "nextvisualizer": "Next-Visualizer"}
PROFILE_WORKFLOW = ".github/workflows/profile-contributors.yml"

# Platform names only. Actual minimums always come from the corresponding build.
# https://developer.android.com/guide/topics/manifest/uses-sdk-element
ANDROID_NAMES = {
    21: "5.0", 22: "5.1", 23: "6.0", 24: "7.0", 25: "7.1", 26: "8.0",
    27: "8.1", 28: "9", 29: "10", 30: "11", 31: "12", 32: "12L",
    33: "13", 34: "14", 35: "15", 36: "16", 37: "17",
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def positive(value, name):
    require(type(value) is int and 0 < value <= 2_147_483_647, f"Invalid {name}")
    return value


def word(value):
    require(isinstance(value, str) and re.fullmatch(r"[A-Za-z][A-Za-z0-9.+-]{0,24}", value), "Invalid label")
    return value


def one(pattern, text, name):
    matches = re.findall(pattern, text, re.MULTILINE)
    require(len(matches) == 1, f"Expected one {name} declaration")
    return matches[0]


def gradle_number(value, versions, name):
    ref = re.fullmatch(r"libs\.versions\.([a-zA-Z0-9]+)\.get\(\)\.toInt\(\)", value)
    if ref:
        value = versions.get(ref[1])
    require(isinstance(value, str) and re.fullmatch(r"[0-9]{1,5}", value), f"Invalid {name}")
    return int(value)


def gradle_sdks(build, versions):
    values = {}
    for key in ("minSdk", "targetSdk", "maxSdk", "compileSdk"):
        expressions = re.findall(rf"(?m)(?:^|[;{{])\s*{key}(?:Version)?\s*=\s*([^\n;}}]+)", build)
        calls = re.findall(rf"(?m)(?:^|[;{{])\s*{key}(?:Version)?\(([^;\n}}]+)\)", build)
        if key == "compileSdk" and re.search(r"\bcompileSdk\s*\{", build):
            expressions.append(one(r"compileSdk\s*\{\s*version\s*=\s*release\(([^\n]+)\)", build, key))
            if "minorApiLevel" in build:
                minor = one(r"^\s*minorApiLevel\s*=\s*([^\n}]+)", build, "minorApiLevel")
                values["compileSdkMinor"] = gradle_number(minor.strip(), versions, "minorApiLevel")
        declarations = expressions + calls
        require(len(declarations) <= 1, f"Ambiguous {key}")
        if declarations:
            values[key] = positive(gradle_number(declarations[0].strip(), versions, key), key)
        else:
            require(not re.search(rf"\b{key}(?:Version)?\b", build), f"Unsupported {key} syntax")

    return values


def manifest_sdks(manifest):
    require("<!DOCTYPE" not in manifest, "Unexpected manifest DTD")
    root = ElementTree.fromstring(manifest)
    nodes = root.findall("uses-sdk")
    require(root.tag == "manifest" and len(nodes) <= 1, "Invalid manifest")
    if not nodes:
        return {}
    values = {}
    for key in ("minSdk", "targetSdk", "maxSdk"):
        attr = nodes[0].get("{http://schemas.android.com/apk/res/android}" + key + "Version")
        if attr is not None:
            values[key] = positive(gradle_number(attr, {}, key), key)
    return values


def sdk_values(build, versions, manifest, app):
    values = gradle_sdks(build, versions)
    if manifest is not None:
        for key, number in manifest_sdks(manifest).items():
            require(values.setdefault(key, number) == number, f"Conflicting {key}")
    minimum = values["minSdk"]
    compile_sdk = values["compileSdk"]
    maximum = values.setdefault("maxSdk", None)
    require(minimum <= compile_sdk and (maximum is None or minimum <= maximum), "Inconsistent SDK range")
    if app or "targetSdk" in values:
        require(minimum <= values["targetSdk"] <= compile_sdk, "Inconsistent target SDK")
    values["android"] = ANDROID_NAMES.get(minimum)
    return values


def gradle(read, path):
    catalog = tomllib.loads(read(CATALOG))
    build = re.sub(r"/\*.*?\*/|//[^\n]*", "", read(path), flags=re.DOTALL)
    require(catalog["versions"].get("kotlin"), "Missing Kotlin version")
    return catalog, build


def dependency(build, catalog, alias, group, artifact):
    library = catalog["libraries"][alias]
    ref = library["version"]["ref"]
    require(library["group"] == group and library["name"] == artifact and catalog["versions"].get(ref),
            f"Missing dependency {alias}")
    require(f"implementation(libs.{alias.replace('-', '.')})" in build, f"Unused dependency {alias}")


def android(read, module=None, tag=None):
    catalog, build = gradle(read, "build.gradle.kts" if module else APP_BUILD)
    manifest = read(LIBRARY_MANIFEST if module else APP_MANIFEST)
    require(manifest is not None or module == "nextvisualizer", "Missing manifest")
    data = sdk_values(build, catalog["versions"], manifest, not module)
    if not module:
        require("alias(libs.plugins.kotlin.multiplatform)" in build, "Missing Kotlin plugin")
        dependency(build, catalog, "compose-ui", "androidx.compose.ui", "ui")
        dependency(build, catalog, "media3-exoplayer", "androidx.media3", "media3-exoplayer")
        data["stack"] = ["Kotlin", "Jetpack Compose", "Media3"]
        if tag:
            require(tag.removeprefix("v") == catalog["versions"]["nzikVersionName"], "Release tag mismatch")
            data["tag"] = tag
        return data

    require('kotlin("android")' in build, "Missing Kotlin Android plugin")
    if module == "nextvisualizer":
        dependency(build, catalog, "math3", "org.apache.commons", "commons-math3")
        data["stack"] = ["Kotlin", "Apache Commons Math"]
    else:
        dependency(build, catalog, "ktor-core", "io.ktor", "ktor-client-core")
        dependency(build, catalog, "ktor-okhttp", "io.ktor", "ktor-client-okhttp")
        data["stack"] = ["Kotlin", "Ktor", "OkHttp"]
        if module == "betterlyrics":
            parser = read("src/main/kotlin/app/n_zik/android/betterlyrics/TTMLParser.kt")
            require(re.search(r"\b(?:class|object)\s+TTMLParser\b", parser), "Missing TTML parser")
            data["stack"][-1] = "TTML"
    return data


def linux_architecture(build, versions):
    arch = one(r'"--arch=([a-z0-9_]+)"', build, "Flatpak architecture")
    filename_arch = one(r'^\s*val flatpakFileName\s*=\s*channelArtifactName\("[^"\n]+-([a-z0-9_]+)\.flatpak"\)',
                        build, "Flatpak filename")
    label = {"x86_64": "x64", "aarch64": "arm64"}.get(arch)
    require(label and filename_arch == arch, "Inconsistent Flatpak architecture")
    runtime = one(r'^\s*val vlcLinuxTarballName\s*=\s*"vlc-[^"\n]+-linux-([a-z0-9]+)\.tar\.gz"',
                  build, "VLC archive")
    require(runtime == label and versions["vlc-linux-tarball-url"].endswith(f"-linux-{label}.tar.gz"),
            "Inconsistent Linux VLC architecture")
    return label


def desktop(read):
    requirements = json.loads(read(".github/requirements.json"))
    windows = requirements["windows"]
    require(isinstance(windows, list) and 0 < len(windows) <= 6, "Invalid Windows requirements")
    require([positive(n, "Windows version") for n in windows] == sorted(set(windows)), "Invalid Windows order")
    phone = word(requirements["pairedPhone"])
    catalog, build = gradle(read, APP_BUILD)
    require("alias(libs.plugins.kotlin.jvm)" in build and "implementation(compose.desktop.currentOs)" in build,
            "Missing Desktop plugins")
    dependency(build, catalog, "vlcj", "uk.co.caprica", "vlcj")
    architecture = linux_architecture(build, catalog["versions"])
    return {
        "platforms": "Windows " + "/".join(map(str, windows)) + " · Linux " + architecture,
        "phone": phone,
        "linuxPlayer": "VLC",
        "bundledPackage": "Flatpak",
        "jdk": positive(int(one(r"\bjvmToolchain\(([0-9]+)\)", build, "JVM toolchain")), "JDK"),
        "stack": ["Kotlin", "Compose Desktop", "VLC"],
    }


def workspace(read):
    requirements = json.loads(read(".github/requirements.json"))
    tools = requirements["tools"]
    require(isinstance(tools, list) and 0 < len(tools) <= 8, "Invalid workspace tools")
    require(json.loads(read("skills-lock.json"))["skills"]["bmad"]["skillPath"], "Missing BMad skill")
    return {
        "nodeMinimum": positive(requirements["nodeMinimum"], "Node.js version"),
        "tools": [word(item) for item in tools],
        "stack": ["BMad skills"],
    }


def themes(read):
    python = read(".github/scripts/validate_catalog.py")
    javascript = read(".github/scripts/validate_submission.cjs")
    declaration = one(r"^MINIMUM_PUBLISHED_VERSION_CODES\s*=\s*\{([0-9:, ]+)\}\s*$", python, "format minima")
    minima = [list(map(int, pair.split(":"))) for pair in declaration.split(",")]
    node = one(r"^const minimumVersionCodeByAppearance = new Map\((\[[\[\]0-9, ]+\])\);", javascript, "format map")
    require(minima == json.loads(node) and len(minima) >= 2, "Inconsistent catalog validators")
    formats = {}
    previous = 0
    for expected, (number, minimum) in enumerate(minima, start=1):
        require(number == expected and positive(minimum, "app code") > previous, "Invalid format order")
        previous = minimum
        schema = json.loads(read(f"catalog/schemas/v{number}/theme.schema.json"))
        properties = schema["properties"]
        require(schema["$schema"].startswith("https://json-schema.org/") and
                properties["schemaVersion"]["const"] == number and
                "minVersionCode" in properties["compatibility"]["required"], "Invalid theme schema")
        suffix = "" if number == 1 else f"-v{number}"
        index = json.loads(read(f"catalog/themes/index{suffix}.json"))
        require(isinstance(index["themes"], list), "Missing catalog")
        if number > 1:
            ceiling = positive(index["legacyMaxVersionCode"], "legacy app code")
            require(ceiling == minima[1][1] - 1, "Inconsistent legacy ceiling")
            formats["v1"]["maximum"] = ceiling
        formats[f"v{number}"] = {"minimum": minimum}
    return {"formats": formats, "format": "JSON Schema", "checks": ["Python", "Node.js"]}


def website(read):
    html = read("index.html")
    require("<!doctype html>" in html.lower() and 'href="css/' in html and 'src="js/' in html,
            "Missing static site assets")
    require(not json.loads(read("vercel.json")).get("buildCommand"), "Unexpected website build")
    return {"hosting": "Static web server", "build": "None required", "stack": ["HTML", "CSS", "JavaScript"]}


def organization(workflow):
    runner = word(one(r"^\s*runs-on:\s*([\w.-]+)\s*$", workflow, "profile runner"))
    python = one(r"^\s*python([0-9]+)\s+\.github/scripts/profile-contributors\.py\s*$", workflow, "Python")
    require("uses: actions/checkout@" in workflow, "Missing Actions checkout")
    return {"runner": runner, "automation": "GitHub Actions", "scripts": f"Python {positive(int(python), 'Python')}"}
