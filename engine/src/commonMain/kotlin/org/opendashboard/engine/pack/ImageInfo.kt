package org.opendashboard.engine.pack

/** What the first bytes of an image file say about it. The engine never decodes pictures; painters do. */
class ImageInfo internal constructor(val type: String, val width: Int, val height: Int) {
    companion object {
        /** Null if the bytes are neither a PNG nor a JPEG file or its size cannot be found. */
        fun read(b: ByteArray): ImageInfo? {
            if (b.size >= 24 && u8(b, 0) == 0x89 && u8(b, 1) == 0x50 && u8(b, 2) == 0x4E && u8(b, 3) == 0x47 && u8(b, 12) == 0x49 && u8(b, 13) == 0x48) {
                return sized("png", (u16(b, 16) shl 16) or u16(b, 18), (u16(b, 20) shl 16) or u16(b, 22))
            }
            if (b.size >= 4 && u8(b, 0) == 0xFF && u8(b, 1) == 0xD8) {
                var p = 2
                while (p + 9 < b.size) {
                    if (u8(b, p) != 0xFF) return null
                    val marker = u8(b, p + 1)
                    if (marker == 0xFF) {
                        p++
                        continue
                    }
                    // The frame headers hold the size; 0xC4, 0xC8 and 0xCC are other segments in between.
                    if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                        return sized("jpeg", u16(b, p + 7), u16(b, p + 5))
                    }
                    if (marker == 0xD9 || marker == 0xDA) return null
                    p += if (marker == 0x01 || marker in 0xD0..0xD8) 2 else 2 + u16(b, p + 2)
                }
            }
            return null
        }

        private fun sized(type: String, w: Int, h: Int): ImageInfo? = if (w > 0 && h > 0) ImageInfo(type, w, h) else null

        private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 255

        private fun u16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    }
}
