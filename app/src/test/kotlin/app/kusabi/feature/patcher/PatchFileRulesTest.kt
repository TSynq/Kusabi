package app.kusabi.feature.patcher

import app.kusabi.feature.patcher.data.ApkSplitInfo
import app.kusabi.feature.patcher.data.PatchFileContents
import app.kusabi.feature.patcher.data.patchFileContents
import app.kusabi.feature.patcher.data.requireInstallSpace
import app.kusabi.feature.patcher.data.requireUpdateVersion
import app.kusabi.feature.patcher.data.selectSplits
import app.kusabi.feature.patcher.domain.RejectedPatchFile
import app.kusabi.feature.patcher.domain.RejectedPatchFile.Reason
import java.util.zip.ZipEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class PatchFileRulesTest {
    @Test
    fun `a root manifest identifies a single APK even if it contains other APK files`() {
        assertEquals(PatchFileContents.SingleApk, contents("AndroidManifest.xml", "assets/something.apk"))
    }

    @Test
    fun `a bundle uses only APK files at any depth`() {
        val archive = assertIs<PatchFileContents.Archive>(
            contents("AndroidManifest.xml/", "metadata.json", "nested/AndroidManifest.xml", "../base.apk", "splits/config.en.APK"),
        )
        assertEquals(listOf("../base.apk", "splits/config.en.APK"), archive.apks.map { it.name })
        assertEquals(Reason.NO_BASE, assertFailsWith<RejectedPatchFile> { contents("readme.txt") }.reason)
    }

    @Test
    fun `duplicate entry names and duplicate APK names are rejected`() {
        assertEquals(Reason.DUPLICATE_NAMES, assertFailsWith<RejectedPatchFile> {
            contents("base.apk", "base.apk")
        }.reason)
        assertEquals(Reason.DUPLICATE_NAMES, assertFailsWith<RejectedPatchFile> {
            contents("first/base.apk", "second/BASE.APK")
        }.reason)
        assertEquals(Reason.DUPLICATE_NAMES, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(ApkSplitInfo("config.en"), ApkSplitInfo("config.en")), emptyList(), false)
        }.reason)
    }

    @Test
    fun `the first available device ABI wins and other splits are kept`() {
        val splits = listOf(
            "config.armeabi_v7a.apk", "split_config.arm64_v8a.apk", "config.x86.apk",
            "config.ja", "split_config.xxhdpi.apk", "feature",
        )
        val abis = listOf("x86_64", "arm64-v8a", "armeabi-v7a")
        val apks = splits.map { ApkSplitInfo(it) }
        assertEquals(splits.slice(listOf(1, 3, 4, 5)), selectSplits(apks, abis, true))
        assertEquals(listOf(splits[0], splits[3], splits[4], splits[5]), selectSplits(apks, listOf("armeabi-v7a"), true))
    }

    @Test
    fun `both split-required flags reject a base with no splits`() {
        val base = ApkSplitInfo(null)
        assertEquals(Reason.MISSING_SPLITS, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(base), emptyList(), true)
        }.reason)
        assertEquals(Reason.MISSING_SPLITS, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(base.copy(isRequired = true)), emptyList(), false)
        }.reason)
        assertEquals(emptyList(), selectSplits(listOf(base), emptyList(), false))
        assertEquals(listOf("feature"), selectSplits(listOf(base, ApkSplitInfo("feature")), emptyList(), true))
    }

    @Test
    fun `requirements and providers both come from the selected APKs`() {
        val base = ApkSplitInfo(null, requiredTypes = setOf("base__abi", "base__density"))
        val arm = ApkSplitInfo("config.arm64_v8a", types = setOf("base__abi"))
        val x86 = ApkSplitInfo("config.x86", requiredTypes = setOf("unused"), types = setOf("base__density"))
        val density = ApkSplitInfo("screen", types = setOf("base__density"))
        val feature = ApkSplitInfo("feature", requiredTypes = setOf("feature__language"))
        val language = ApkSplitInfo("feature.config.ja", types = setOf("feature__language"))
        val abis = listOf("arm64-v8a")

        assertEquals(Reason.MISSING_SPLITS, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(base, arm, x86), abis, false)
        }.reason)
        assertEquals(Reason.MISSING_SPLITS, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(base, arm, x86, density, feature), abis, false)
        }.reason)
        assertEquals(
            listOf(arm.name, density.name, feature.name, language.name),
            selectSplits(listOf(base, arm, x86, density, feature, language), abis, false),
        )
    }

    @Test
    fun `a bundle with ABI splits for other processors is rejected`() {
        assertEquals(Reason.UNSUPPORTED_ABI, assertFailsWith<RejectedPatchFile> {
            selectSplits(listOf(ApkSplitInfo("config.x86"), ApkSplitInfo("config.hdpi")), listOf("arm64-v8a"), false)
        }.reason)
    }

    @Test
    fun `installer needs enough space for a copy of every signed APK`() {
        val sizes = listOf(60L, 40L)
        assertEquals(Reason.NOT_ENOUGH_SPACE, assertFailsWith<RejectedPatchFile> {
            requireInstallSpace(99L, sizes)
        }.reason)
        requireInstallSpace(100L, sizes)
    }

    private fun contents(vararg names: String) = patchFileContents(names.map(::ZipEntry))

    @Test
    fun `an update requires at least the installed version code`() {
        val installed = 0x1_0000_0000L
        assertEquals(Reason.OLDER_THAN_INSTALLED, assertFailsWith<RejectedPatchFile> {
            requireUpdateVersion(installed - 1, installed)
        }.reason)
        requireUpdateVersion(installed, installed)
        requireUpdateVersion(installed + 1, installed)
        requireUpdateVersion(1L, null)
    }
}
