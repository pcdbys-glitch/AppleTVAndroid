package cc.ysmao.appletv

internal fun HomePluginConfig.isAdExempt(tier: MemberTier): Boolean = when (tier) {
    MemberTier.NONE -> false
    MemberTier.VIP -> adVipFree == 1
    MemberTier.SVIP -> adSvipFree == 1
}

internal fun HomePluginConfig.hasAdExemptions(): Boolean = adVipFree == 1 || adSvipFree == 1

internal fun HomePluginConfig.isAdExempt(member: MemberInfoData?): Boolean =
    member?.let { isAdExempt(resolveMemberTier(it.memberType, it.isVip, it.isExperience)) } == true
