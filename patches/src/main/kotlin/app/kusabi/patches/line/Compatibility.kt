package app.kusabi.patches.line

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

val COMPATIBILITY_LINE = Compatibility(
    name = "LINE",
    packageName = "jp.naver.line.android",
    apkFileType = ApkFileType.APKM,
    // The current certificate and the one it was rotated from.
    signatures = setOf(
        "e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8",
        "e682fe0bcd60907dfed515e0b8a4de03aa1c281d111a07833986602b6098afd2",
    ),
    targets = listOf(AppTarget(version = "26.20.0", minSdk = 32)),
)
