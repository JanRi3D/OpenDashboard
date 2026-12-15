package org.opendashboard.engine

private external val process: dynamic

actual fun readFixture(path: String): ByteArray {
    val folder: String = process.env.OD_FIXTURES.unsafeCast<String>()
    val buffer = readFileSync("$folder/$path")
    val length: Int = buffer.length.unsafeCast<Int>()
    val bytes = ByteArray(length)
    for (i in 0 until length) bytes[i] = buffer[i].unsafeCast<Int>().toByte()
    return bytes
}
