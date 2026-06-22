package me.pixka.iot.o

/** Manual GPIO call from UI — matches device URL /run?port=D8&value=1&delay=200 */
data class GpioRunRequest(
    var port: String,
    var value: Int? = 1,
    var delay: Long? = 0,
    var wait: Long? = 0,
)

data class GpioRunResponse(
    val ok: Boolean,
    val url: String,
    val message: String? = null,
)
