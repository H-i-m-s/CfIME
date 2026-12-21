package com.kingzcheung.xime.update

/**
 * 未读新版本红点的判定（纯逻辑，不碰偏好与界面）：
 * 只在支持应用内更新、开着自动检查、查到的正式版比装着的新，且还没看过、也没被用户跳过时亮。
 */
internal fun unreadUpdateBadge(
    supported: Boolean,
    autoCheck: Boolean,
    currentVersion: String,
    availableVersion: String?,
    seenVersion: String?,
    skippedVersion: String?,
): Boolean {
    if (!supported || !autoCheck) return false
    if (availableVersion.isNullOrBlank()) return false
    if (!AppUpdateCatalog.isNewer(availableVersion, currentVersion)) return false
    if (skippedVersion != null && AppUpdateCatalog.compareVersions(availableVersion, skippedVersion) <= 0) return false
    return seenVersion == null || AppUpdateCatalog.compareVersions(availableVersion, seenVersion) > 0
}

/** 把 [version] 记为已看时应该写入的版本号；不比已看的版本新（或版本号为空）时返回 null，不必写。 */
internal fun nextSeenUpdateBadgeVersion(seenVersion: String?, version: String): String? {
    if (version.isBlank()) return null
    return if (seenVersion == null || AppUpdateCatalog.compareVersions(version, seenVersion) > 0) version else null
}
