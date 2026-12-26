package cc.ysmao.appletv

internal fun HomePluginConfig.isAdExempt(tier: MemberTier): Boolean = when (tier) {
    MemberTier.NONE -> false
    MemberTier.VIP -> adVipFree == 1
    MemberTier.SVIP -> adSvipFree == 1
}
