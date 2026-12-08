#!/usr/bin/env python3
"""
Pix2D build-configuration linter.

The Gradle/AGP toolchain cannot run in every environment (it needs the Android
SDK, Google Maven and a Gradle distribution). This script checks the parts of
the build that historically break *before* Kotlin even compiles, so failures are
caught locally in a second instead of after a multi-minute CI build:

  * files referenced by the build scripts exist (proguard, manifests, res)
  * every XML resource parses and every @color/@style/@drawable/@string/@mipmap
    reference resolves, in every module that contributes resources
  * the launcher activity declared in the app manifest exists in Kotlin sources
  * activities declared in the manifest resolve to real classes
  * module dependencies point at real Gradle modules
  * no stray file is compiled from the wrong source set

Exit code is non-zero when a problem is found.

Usage:  python3 tools/check_build_config.py
"""

from __future__ import annotations

import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODULES = ["engine", "editor", "app"]
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

problems: list[str] = []
notes: list[str] = []


def fail(message: str) -> None:
    problems.append(message)


def ok(message: str) -> None:
    notes.append(message)


# --------------------------------------------------------------------------
# helpers
# --------------------------------------------------------------------------

def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def module_dir(module: str) -> Path:
    return ROOT / module


def kotlin_sources(module: str) -> list[Path]:
    return sorted((module_dir(module) / "src" / "main" / "java").rglob("*.kt"))


def declared_classes(module: str) -> set[str]:
    """Fully-qualified names of top-level classes/objects declared in Kotlin."""
    found: set[str] = set()
    pattern = re.compile(r"^\s*(?:@\w+\s*)*(?:abstract\s+|open\s+|sealed\s+|data\s+|internal\s+)*"
                         r"(?:class|object|interface|enum\s+class)\s+(\w+)", re.MULTILINE)
    for path in kotlin_sources(module):
        text = read(path)
        package = re.search(r"^\s*package\s+([\w.]+)", text, re.MULTILINE)
        if not package:
            continue
        for name in pattern.findall(text):
            found.add(f"{package.group(1)}.{name}")
    return found


def resource_dirs(module: str) -> list[Path]:
    res = module_dir(module) / "src" / "main" / "res"
    return [res] if res.is_dir() else []


def collect_resources(modules: list[str]) -> dict[str, set[str]]:
    """type -> set of names, merged across modules (libraries contribute too)."""
    table: dict[str, set[str]] = {}
    for module in modules:
        for res in resource_dirs(module):
            for values_dir in res.glob("values*"):
              if not values_dir.is_dir():
                continue
              for value_file in values_dir.glob("*.xml"):
                try:
                    root = ET.parse(value_file).getroot()
                except ET.ParseError as exc:
                    fail(f"{value_file.relative_to(ROOT)}: XML parse error: {exc}")
                    continue
                for child in root:
                    if not isinstance(child.tag, str):
                        continue
                    name = child.attrib.get("name")
                    if name:
                        table.setdefault(child.tag, set()).add(name)
            for res_type_dir in res.iterdir():
                if not res_type_dir.is_dir() or res_type_dir.name == "values":
                    continue
                # Densities and API qualifiers are folder suffixes:
                # mipmap-anydpi-v26, drawable-hdpi, values-night ...
                res_type = res_type_dir.name.split("-")[0]
                for file in res_type_dir.iterdir():
                    table.setdefault(res_type, set()).add(file.name.split(".")[0])
    return table


REFERENCE = re.compile(r"@(?:\+)?(?:android:)?(\w+)/([\w.]+)")


def check_references(resources: dict[str, set[str]]) -> None:
    """Every @type/name must resolve against the merged resource table."""
    android_types = {"android"}
    for module in MODULES:
        for res in resource_dirs(module):
            for xml_file in res.rglob("*.xml"):
                try:
                    text = read(xml_file)
                except UnicodeDecodeError:
                    continue
                for res_type, name in REFERENCE.findall(text):
                    if res_type in android_types:
                        continue
                    if res_type in ("id",):
                        continue  # ids may be created inline with @+id
                    pool = resources.get(res_type)
                    if not pool:
                        fail(f"{xml_file.relative_to(ROOT)}: references @{res_type}/{name} "
                             f"but no {res_type} resources exist")
                        continue
                    if name not in pool:
                        fail(f"{xml_file.relative_to(ROOT)}: unresolved reference "
                             f"@{res_type}/{name} (known: {', '.join(sorted(pool)[:6])}…)")


# --------------------------------------------------------------------------
# checks
# --------------------------------------------------------------------------

def check_gradle_files() -> None:
    expected = ["settings.gradle.kts", "build.gradle.kts", "gradle.properties"]
    for name in expected:
        if not (ROOT / name).is_file():
            fail(f"missing {name}")

    settings = read(ROOT / "settings.gradle.kts")
    included: set[str] = set()
    for group in re.findall(r"include\(([^)]*)\)", settings):
        included.update(re.findall(r"[\"']:([A-Za-z0-9_]+)[\"']", group))
    for module in MODULES:
        if module not in included:
            fail(f"settings.gradle.kts does not include :{module}")
        if not (module_dir(module) / "build.gradle.kts").is_file():
            fail(f"module {module} has no build.gradle.kts")
    ok(f"settings includes {sorted(included)}")

    # project(...) dependencies must point at included modules
    for module in MODULES:
        script = module_dir(module) / "build.gradle.kts"
        if not script.is_file():
            continue
        for dep in re.findall(r'implementation\(project\(":(\w+)"\)\)', read(script)):
            if dep not in included:
                fail(f"{module}/build.gradle.kts depends on unknown module :{dep}")

    # The release build type references proguard-rules.pro; AGP fails if absent.
    for module in MODULES:
        script = module_dir(module) / "build.gradle.kts"
        if not script.is_file():
            continue
        text = read(script)
        if "getDefaultProguardFile" in text or "proguardFiles" in text:
            candidate = module_dir(module) / "proguard-rules.pro"
            if not candidate.is_file():
                fail(f"{module}/build.gradle.kts declares proguardFiles but "
                     f"{module}/proguard-rules.pro is missing")

    # wrapper must be complete
    wrapper_props = ROOT / "gradle" / "wrapper" / "gradle-wrapper.properties"
    if not wrapper_props.is_file():
        fail("gradle/wrapper/gradle-wrapper.properties is missing")
    else:
        if "distributionUrl" not in read(wrapper_props):
            fail("gradle-wrapper.properties has no distributionUrl")
    for entry in ("gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar"):
        if not (ROOT / entry).is_file():
            fail(f"missing {entry}")


def check_build_dependencies() -> None:
    """
    Catch dependency mistakes that only surface at dex/packaging time:

      * a library pulling in a Maven artifact that duplicates an Android
        framework class (org.json, org.apache.http, ...) fails with
        "Duplicate class ... found in modules" during minify/dex
      * referencing a proguard/consumer rule file that is not committed
    """
    framework_duplicates = {
        "org.json:json": "org.json is part of the Android framework; the Maven copy "
                         "duplicates framework classes at dex time",
        "org.apache.httpcomponents": "org.apache.http ships with Android; a Maven copy "
                                     "causes duplicate-class errors",
        "commons-logging": "commons-logging clashes with Android's implementation",
    }
    for module in MODULES:
        script = module_dir(module) / "build.gradle.kts"
        if not script.is_file():
            continue
        text = read(script)
        for artifact, why in framework_duplicates.items():
            # compileOnly is safe: nothing is packaged, the framework provides the
            # class at runtime. Only a packaged (implementation/api) copy duplicates.
            for line in text.splitlines():
                if artifact in line and "compileOnly" not in line and not line.strip().startswith("//"):
                    fail(f"{module}/build.gradle.kts depends on {artifact}: {why}")

        # Every rule file mentioned must exist next to the module script.
        for rule in re.findall(r'consumerProguardFiles\(([^)]*)\)', text):
            for name in re.findall(r'"([^"]+)"', rule):
                if not (module_dir(module) / name).is_file():
                    fail(f"{module}/build.gradle.kts references {name}, which does not exist")
        for name in re.findall(r'^(?!.*getDefaultProguardFile)["\']([\w.-]+\.pro)$', text, re.MULTILINE):
            if not (module_dir(module) / name).is_file():
                fail(f"{module}/build.gradle.kts references {name}, which does not exist")

    ok("no framework-duplicating dependencies or missing rule files")


def check_manifests(resources: dict[str, set[str]]) -> None:
    for module in MODULES:
        manifest = module_dir(module) / "src" / "main" / "AndroidManifest.xml"
        if not manifest.is_file():
            if module == "app":
                fail("app/src/main/AndroidManifest.xml is missing")
            continue
        try:
            root = ET.parse(manifest).getroot()
        except ET.ParseError as exc:
            fail(f"{manifest.relative_to(ROOT)}: XML parse error: {exc}")
            continue

        application = root.find("application")
        if application is None:
            # Library modules legitimately ship no <application>; they only
            # contribute features/permissions that merge into the app manifest.
            if module == "app":
                fail(f"{manifest.relative_to(ROOT)}: no <application> element")
            else:
                ok(f"{manifest.relative_to(ROOT)}: library manifest (no <application>)")
            continue

        # theme/label/icon must resolve
        for attr in ("theme", "label", "icon"):
            value = application.attrib.get(ANDROID_NS + attr)
            if value and value.startswith("@"):
                res_type, _, name = value[1:].partition("/")
                if res_type not in ("android:",) and name not in resources.get(res_type, set()):
                    fail(f"{manifest.relative_to(ROOT)}: application {attr} {value} unresolved")

        launchers = 0
        declared: list[tuple[str, str]] = []
        for activity in application.findall("activity"):
            name = activity.attrib.get(ANDROID_NS + "name", "")
            declared.append(("activity", name))
            for intent_filter in activity.findall("intent-filter"):
                actions = {a.attrib.get(ANDROID_NS + "name") for a in intent_filter.findall("action")}
                categories = {c.attrib.get(ANDROID_NS + "name") for c in intent_filter.findall("category")}
                if ("android.intent.action.MAIN" in actions
                        and "android.intent.category.LAUNCHER" in categories):
                    launchers += 1
        for service in application.findall("service"):
            declared.append(("service", service.attrib.get(ANDROID_NS + "name", "")))

        if module == "app" and launchers != 1:
            fail(f"{manifest.relative_to(ROOT)}: expected exactly one launcher activity, found {launchers}")

        resolved = check_class_refs(module, manifest, declared)
        ok(f"{manifest.relative_to(ROOT)}: {len(declared)} component(s) declared, {resolved} resolved")

        for activity in application.findall("activity"):
            theme = activity.attrib.get(ANDROID_NS + "theme")
            if theme and theme.startswith("@"):
                res_type, _, name = theme[1:].partition("/")
                if name not in resources.get(res_type, set()):
                    fail(f"{manifest.relative_to(ROOT)}: activity theme {theme} unresolved")

    # Styles that reference a parent theme must use a parent we rely on.
    for module in MODULES:
        for res in resource_dirs(module):
            for value_file in (res / "values").glob("*.xml"):
                text = read(value_file)
                for parent in re.findall(r'<style[^>]*parent="([^"]+)"', text):
                    if parent.startswith("Theme.") or parent.startswith("android:"):
                        continue  # ours, resolved separately
                    ok(f"style parent {parent} assumed provided by a dependency")


def check_class_refs(module: str, manifest: Path, declared: list[tuple[str, str]]) -> int:
    """Manifest component names must exist in this or a dependency module."""
    search_modules = ["app", "editor", "engine"]
    known: set[str] = set()
    for candidate in search_modules:
        known |= declared_classes(candidate)

    app_package = "com.pix2d.app"
    script = module_dir("app") / "build.gradle.kts"
    if script.is_file():
        match = re.search(r'namespace\s*=\s*"([\w.]+)"', read(script))
        if match:
            app_package = match.group(1)

    resolved = 0
    for kind, name in declared:
        if not name:
            fail(f"{manifest.relative_to(ROOT)}: {kind} without android:name")
            continue
        if name.startswith("."):
            fqcn = app_package + name
        elif "." not in name:
            fqcn = f"{app_package}.{name}"
        else:
            fqcn = name
        if fqcn in known:
            resolved += 1
        else:
            fail(f"{manifest.relative_to(ROOT)}: {kind} {name} -> {fqcn} has no Kotlin source")
    return resolved


def check_source_layout() -> None:
    for module in MODULES:
        sources = kotlin_sources(module)
        if not sources:
            fail(f"module {module} has no Kotlin sources")
            continue
        for path in sources:
            text = read(path)
            package = re.search(r"^\s*package\s+([\w.]+)", text, re.MULTILINE)
            if not package:
                fail(f"{path.relative_to(ROOT)}: no package declaration")
                continue
            expected_dir = module_dir(module) / "src" / "main" / "java" / Path(*package.group(1).split("."))
            if path.parent != expected_dir:
                fail(f"{path.relative_to(ROOT)}: package {package.group(1)} does not match its directory")
            if "\ufffd" in text:
                fail(f"{path.relative_to(ROOT)}: contains a Unicode replacement character (encoding damage)")
        ok(f"{module}: {len(sources)} Kotlin file(s) in the right source set")

    # No Kotlin outside a compiled source set. Unit tests live in src/test/java and
    # are compiled by Gradle, so they are a legitimate source set too.
    for stray in ROOT.rglob("*.kt"):
        parts = stray.relative_to(ROOT).parts
        relative = "/".join(parts)
        in_main = "src/main/java" in relative
        in_test = "src/test/java" in relative
        if parts[0] not in MODULES and parts[0] != "tools":
            fail(f"stray Kotlin file outside a source set: {stray.relative_to(ROOT)}")
        elif parts[0] in MODULES and not (in_main or in_test):
            fail(f"stray Kotlin file outside src/main/java or src/test/java: {stray.relative_to(ROOT)}")
    for module in MODULES:
        tests = sorted((module_dir(module) / "src" / "test" / "java").rglob("*.kt")) \
            if (module_dir(module) / "src" / "test" / "java").is_dir() else []
        if tests:
            ok(f"{module}: {len(tests)} unit test file(s)")


APP_FLOW_TEST = Path("app") / "src" / "test" / "java" / "com" / "pix2d" / "app" / "ProjectFlowTest.kt"


def check_app_flow_tests() -> None:
    """
    The "create a project, open the Maker" flow is the one that crashed on device
    and the one CI used to skip. Keep it covered: the Robolectric test must exist,
    run the dashboard, create a project through the real code path, and start the
    Maker on it.
    """
    path = ROOT / APP_FLOW_TEST
    if not path.is_file():
        fail(f"{APP_FLOW_TEST} is missing; the app flow would be untested")
        return
    text = read(path)
    expected = [
        ("dashboard launch", "MainActivity::class.java"),
        ("project creation", "Project.create("),
        ("Maker launch", "EditorActivity::class.java"),
        ("scene validation", "ProjectStore.validate("),
    ]
    for label, needle in expected:
        if needle not in text:
            fail(f"{APP_FLOW_TEST} no longer covers {label} ({needle})")

    gradle = read(ROOT / "app" / "build.gradle.kts")
    if "org.robolectric:robolectric" not in gradle:
        fail("app/build.gradle.kts has no Robolectric dependency; the flow test cannot run")
    if "isIncludeAndroidResources = true" not in gradle:
        fail("app/build.gradle.kts must enable isIncludeAndroidResources for the flow test")

    ok("app flow test covers dashboard -> create project -> open Maker")


def check_bench_coverage() -> None:
    """
    The headless bench is the only place engine behaviour actually runs in CI, so
    the sources it compiles must cover the project code path that "New Project"
    depends on. A file silently dropped from the bench list would leave that
    untested again.
    """
    script = ROOT / "tools" / "headless" / "run.sh"
    if not script.is_file():
        fail("tools/headless/run.sh is missing")
        return
    text = read(script)
    required = [
        "com/pix2d/engine/project/ProjectStore.kt",
        "com/pix2d/engine/project/ProjectSettings.kt",
        "com/pix2d/engine/utils/Utils.kt",
    ]
    # Only relative-path exclusions can drop a file from the compiled set.
    excluded = set(re.findall(r"!\s*-path\s+'\*/([^']+)'", text)) | \
               set(re.findall(r"!\s*-name\s+'([^']+)'", text))
    for path in required:
        name = Path(path).name
        if name in excluded:
            fail(f"tools/headless/run.sh excludes {name}; the project code path would be untested")
    if "bench/Bench.kt" not in text:
        fail("tools/headless/run.sh does not compile the bench")
    ok("headless bench covers the project creation path")


def check_manifest_permissions() -> None:
    manifest = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"
    if not manifest.is_file():
        return
    text = read(manifest)
    uses_gl = re.search(r'android:glEsVersion="(0x[0-9A-Fa-f]+)"', text)
    if not uses_gl:
        fail("app manifest does not declare an OpenGL ES version requirement")
    elif int(uses_gl.group(1), 16) < 0x30000:
        fail(f"app manifest requests GLES {uses_gl.group(1)}, engine needs 0x00030000")


# --------------------------------------------------------------------------
# CI workflow
# --------------------------------------------------------------------------

WORKFLOW = Path(".github") / "workflows" / "build-apk.yml"


def check_ci_workflow() -> None:
    """
    The APK is produced by CI, so the workflow is part of the build. These
    checks catch the mistakes that leave a run stuck or silently produce no
    artifact: a missing workflow, a bench compiler that drifts away from the
    Kotlin version AGP uses, or a build that never uploads an APK.
    """
    workflow = ROOT / WORKFLOW
    if not workflow.is_file():
        fail(f"{WORKFLOW} is missing; nothing builds the APK")
        return
    text = read(workflow)

    if "assembleDebug" not in text:
        fail(f"{WORKFLOW} never runs :app:assembleDebug")
    if not re.search(r"uses:\s*actions/upload-artifact@v\d+", text):
        fail(f"{WORKFLOW} never uploads the APK artifact")
    if "if-no-files-found: error" not in text:
        fail(f"{WORKFLOW} would pass silently if the APK step produced nothing")
    for trigger in ("push:", "workflow_dispatch:"):
        if trigger not in text:
            fail(f"{WORKFLOW} has no {trigger.rstrip(':')} trigger")

    # The bench must type-check at the same Kotlin language level the APK is
    # compiled with, otherwise CI can pass while the real build fails.
    bench = re.search(r'KOTLIN_COMPILER_VERSION:\s*"([^"]+)"', text)
    gradle = read(ROOT / "build.gradle.kts") if (ROOT / "build.gradle.kts").is_file() else ""
    agp_kotlin = re.search(r'org\.jetbrains\.kotlin\.android"\)\s*version\s*"([^"]+)"', gradle)
    if not bench:
        fail(f"{WORKFLOW} does not pin KOTLIN_COMPILER_VERSION")
    elif agp_kotlin and bench.group(1) != agp_kotlin.group(1):
        fail(f"{WORKFLOW} bench compiler {bench.group(1)} != Gradle Kotlin {agp_kotlin.group(1)}")
    else:
        ok(f"CI bench compiler matches Gradle Kotlin {bench.group(1)}")

    # Every job the build needs must exist, and the artifact name is what the
    # README tells users to download.
    for job in ("verify:", "unit-tests:", "build:"):
        if not re.search(rf"^  {job}", text, re.MULTILINE):
            fail(f"{WORKFLOW} is missing the {job.rstrip(':')} job")
    if "name: Pix2D-debug-apk" not in text:
        fail(f"{WORKFLOW} does not publish the documented artifact name Pix2D-debug-apk")
    if "tools/headless/run.sh" not in text:
        fail(f"{WORKFLOW} does not run the engine bench before building")
    if "tools/check_build_config.py" not in text:
        fail(f"{WORKFLOW} does not run the build-config check before building")
    if ":app:testDebugUnitTest" not in text:
        fail(f"{WORKFLOW} never runs the app flow tests (:app:testDebugUnitTest)")

    ok(f"CI workflow builds, verifies and publishes the APK")


def main() -> int:
    resources = collect_resources(MODULES)
    if not resources:
        fail("no Android resources found")

    check_gradle_files()
    check_build_dependencies()
    check_manifests(resources)
    check_references(resources)
    check_source_layout()
    check_manifest_permissions()
    check_bench_coverage()
    check_app_flow_tests()
    check_ci_workflow()

    print(f"Pix2D build-config check — {len(notes)} passed, {len(problems)} problem(s)")
    for note in notes:
        print(f"  ✓ {note}")
    for problem in problems:
        print(f"  ✗ {problem}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
