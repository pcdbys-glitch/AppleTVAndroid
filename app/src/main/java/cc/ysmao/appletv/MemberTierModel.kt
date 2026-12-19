package cc.ysmao.appletv

enum class MemberTier { NONE, VIP, SVIP }

enum class MemberSurfaceVariant { IDENTITY, BENEFIT, CENTER }

fun resolveMemberTier(
    memberType: String?,
    isVip: Boolean,
    isExperience: Boolean = false
): MemberTier {
    val type = memberType.orEmpty().trim().lowercase()
    return when {
        type == "expired" -> MemberTier.NONE
        isExperience || type == "experience" -> MemberTier.VIP
        isVip -> MemberTier.SVIP
        else -> MemberTier.NONE
    }
}
