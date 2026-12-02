"""Hosted packaging check: fixtures and reference dependencies must stay out of IIM."""
from pathlib import Path
import json
import os
import tomllib
import zipfile

jars = sorted(Path("build/libs").glob("*.jar"))
assert len(jars) == 1, f"Expected exactly one production JAR, got {jars}"
jar = jars[0]
with zipfile.ZipFile(jar) as archive:
    assert archive.testzip() is None, "JAR CRC validation failed"
    names = set(archive.namelist())
    required = {
        "dev/anya/iim/Iim.class",
        "dev/anya/iim/client/IimClient.class",
        "dev/anya/iim/guide/ItemGuideService.class",
        "dev/anya/iim/client/mixin/NativeContainerBackgroundMixin.class",
        "dev/anya/iim/client/mixin/IimKeyboardMixin.class",
        "META-INF/neoforge.mods.toml",
        "iim.client.mixins.json",
    }
    assert required <= names, f"Missing production entry points: {required - names}"
    forbidden = (
        "dev/anya/iim/gametest/", "dev/anya/iim/visualtest/", "dev/anya/iim/packagedtest/", "data/iim_test/", "data/iim_private/", "pack_reference/",
        "com/cobblemon/", "assets/cobblemon/", "data/cobblemon/",
        "dev/emi/", "mezz/jei/", "me/shedaniel/rei/",
    )
    assert not any(name.startswith(forbidden) for name in names), "A test fixture or foreign viewer was bundled"
    assert not any(name.endswith(".jar") for name in names), "Unexpected embedded dependency JAR"
    metadata = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
    assert [mod["modId"] for mod in metadata["mods"]] == ["iim"], "Unexpected mod metadata"
    required_mods = {dependency["modId"] for dependency in metadata["dependencies"]["iim"]
                     if dependency.get("type") == "required"}
    assert required_mods == {"minecraft", "neoforge"}, f"Unexpected required mods: {required_mods}"
    assert metadata["mods"][0]["version"].endswith(os.environ["GITHUB_SHA"][:12]), "Wrong commit stamped into JAR"
    assert any(entry.get("config") == "iim.client.mixins.json" for entry in metadata.get("mixins", [])), "Missing native background hook registration"
    mixins = json.loads(archive.read("iim.client.mixins.json"))
    assert mixins.get("client") == ["NativeContainerBackgroundMixin", "IimKeyboardMixin"] and not mixins.get("mixins"), "Both GUI hooks must remain client-only"

print(f"IIM_ARTIFACT_CHECK_PASS: {jar.name} ({jar.stat().st_size} bytes); standalone IIM, no test fixtures or bundled reference mods")
