package com.nevoit.cirro.data

/** 二维码接口的扫码状态，取值与网易云一致。 */
data class QrCheckStatus(
    val code: Int,
    val message: String,
    val cookie: String?,
) {
    companion object {
        const val EXPIRED = 800
        const val WAITING = 801
        const val SCANNED = 802
        const val CONFIRMED = 803
    }
}
