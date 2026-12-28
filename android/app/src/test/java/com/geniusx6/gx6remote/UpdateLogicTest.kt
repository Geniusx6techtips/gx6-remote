// GX6 Remote — in-app updater logic tests (plain JVM, no Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Run: kotlinc UpdateLogic.kt UpdateLogicTest.kt -include-runtime -d /tmp/u.jar && java -jar /tmp/u.jar
package com.geniusx6.gx6remote

import com.geniusx6.gx6remote.update.ReleaseAsset
import com.geniusx6.gx6remote.update.UpdateLogic

private var passed = 0
private fun check(name: String, actual: Any?, expected: Any?) {
    check(actual == expected) { "FAIL: $name\n  actual=$actual\n  expect=$expected" }
    passed++; println("ok - $name")
}

fun main() {
    // Version comparison: numeric, v-prefix, missing parts, suffixes.
    check("1.6 < 1.10 numeric", UpdateLogic.isNewer("1.10", "1.6"), true)
    check("1.6 == v1.6.0", UpdateLogic.isNewer("v1.6.0", "1.6"), false)
    check("1.6.1 > 1.6", UpdateLogic.isNewer("v1.6.1", "1.6"), true)
    check("1.5 not newer than 1.6", UpdateLogic.isNewer("v1.5.0", "1.6"), false)
    check("suffix ignored", UpdateLogic.isNewer("v1.7-beta", "1.6"), true)
    check("unparseable not newer", UpdateLogic.isNewer("latest", "1.6"), false)
    check("clean v1.6.0", UpdateLogic.cleanVersion("v1.6.0"), "1.6.0")

    // Asset selection: releases carry .deb/.exe/.ps1/checksums too —
    // ONLY the GX6 Remote Android APK may ever be picked.
    fun asset(name: String) = ReleaseAsset(
        name, "https://github.com/Geniusx6techtips/gx6-remote/releases/download/v1.7.0/$name", 1000)
    val mixed = listOf(
        asset("gx6-remote_1.7.0_all.deb"),
        asset("GX6Remote-Setup.exe"),
        asset("install.ps1"),
        asset("SHA256SUMS.txt"),
        asset("gx6-remote-v1.7-release.apk"),
        asset("some-other-app.apk"))
    check("picks release APK from mixed assets",
        UpdateLogic.selectApkAsset(mixed)?.name, "gx6-remote-v1.7-release.apk")
    check("no APK -> null",
        UpdateLogic.selectApkAsset(mixed.filter { !it.name.endsWith(".apk") }), null)
    check("unrelated APK only -> null (never offer wrong app)",
        UpdateLogic.selectApkAsset(listOf(asset("some-other-app.apk"))), null)
    check("http URL rejected",
        UpdateLogic.selectApkAsset(listOf(ReleaseAsset(
            "gx6-remote-v1.7-release.apk", "http://example.com/x.apk", 1))), null)
    check("gx6-remote apk fallback",
        UpdateLogic.selectApkAsset(listOf(asset("gx6-remote-debug.apk")))?.name,
        "gx6-remote-debug.apk")

    // Full GitHub latest-release JSON parse (mixed assets, notes).
    val json = """
        {"tag_name":"v1.7.0","name":"GX6 Remote v1.7.0 — faster",
         "body":"## What's new\n- **Faster** frames\n- Bug fixes\n\nDownload the APK below.",
         "assets":[
           {"name":"gx6-remote_1.7.0_all.deb","size":5000,
            "browser_download_url":"https://github.com/x/gx6-remote_1.7.0_all.deb"},
           {"name":"gx6-remote-v1.7-release.apk","size":1400000,
            "browser_download_url":"https://github.com/x/gx6-remote-v1.7-release.apk"},
           {"name":"install.ps1","size":5000,
            "browser_download_url":"https://github.com/x/install.ps1"}]}
    """.trimIndent()
    val release = UpdateLogic.parseRelease(json)
    check("parse tag", release?.tag, "v1.7.0")
    check("parse version", release?.version, "1.7.0")
    check("parse picks APK not deb/ps1", release?.apk?.name,
        "gx6-remote-v1.7-release.apk")
    check("parse apk size", release?.apk?.sizeBytes, 1400000L)
    check("notes summary strips markdown",
        UpdateLogic.notesSummary(release!!.notes).contains("• Faster frames"), true)
    check("malformed JSON -> null", UpdateLogic.parseRelease("{nope"), null)
    check("missing tag -> null", UpdateLogic.parseRelease("""{"assets":[]}"""), null)
    check("empty notes summary", UpdateLogic.notesSummary(""), "")

    println("UpdateLogicTest: $passed checks passed")
}
