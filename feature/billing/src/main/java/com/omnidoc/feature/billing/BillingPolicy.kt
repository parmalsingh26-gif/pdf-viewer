package com.omnidoc.feature.billing

data class BillingPolicy(
    val freePageLimitBeforeAd: Int = 5,
    val premiumUnlockSku: String = "omnidoc_pro_lifetime"
)
