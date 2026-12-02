package com.raees.assistant

/**
 * Raees v7.1 QR encoder (pure Kotlin, koi library nahi).
 *
 * Byte mode, error correction level M, versions 1-4, mask 0.
 * Algorithm Python reference (/tmp/qr_ref.py) se liya gaya hai aur
 * OpenCV QRCodeDetector se validate hua hai: 8/8 test strings decode
 * hote hain, Urdu text aur WiFi payload samet. 62 bytes se lambi text
 * (UTF-8) par null milta hai, kyunke version 4 se upar supported nahi.
 * Lambi text ke liye user ko chhota text likhne ko kaha jata hai.
 *
 * Reed-Solomon GF(256) primitive polynomial 0x11D, generator 2.
 * Format info: EC level M (00), mask 0 (000), BCH (15,5), XOR 0x5412.
 */
object QrEncoder {

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    private fun rsGenerator(degree: Int): IntArray {
        // lowest-degree-first: gen[0] constant term, gen[degree] leading 1
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val nxt = IntArray(poly.size + 1)
            for (j in poly.indices) {
                nxt[j] = nxt[j] xor gfMul(poly[j], gfExp[i])
                nxt[j + 1] = nxt[j + 1] xor poly[j]
            }
            poly = nxt
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, degree: Int): IntArray {
        val gen = rsGenerator(degree)
        val res = IntArray(degree)
        for (b in data) {
            val factor = b xor res[0]
            for (i in 0 until degree - 1) res[i] = res[i + 1]
            res[degree - 1] = 0
            for (i in 0 until degree) res[i] = res[i] xor gfMul(gen[degree - 1 - i], factor)
        }
        return res
    }

    // version -> (size, dataCodewords, ecPerBlock, numBlocks, alignPositions)
    private data class Ver(val size: Int, val dataCw: Int, val ecPerBlock: Int, val blocks: Int, val align: List<Int>)

    private val versions = mapOf(
        1 to Ver(21, 16, 10, 1, emptyList()),
        2 to Ver(25, 28, 16, 1, listOf(6, 18)),
        3 to Ver(29, 44, 26, 1, listOf(6, 22)),
        4 to Ver(33, 64, 18, 2, listOf(6, 26))
    )
    private val capacityM = mapOf(1 to 14, 2 to 26, 3 to 42, 4 to 62)

    private fun pickVersion(dataLen: Int): Int? {
        for (v in 1..4) if (dataLen <= (capacityM[v] ?: 0)) return v
        return null
    }

    private fun encodeData(data: ByteArray, version: Int): IntArray {
        val ver = versions[version]!!
        val bits = ArrayList<Int>()
        bits.addAll(listOf(0, 1, 0, 0)) // mode byte
        for (i in 7 downTo 0) bits.add((data.size shr i) and 1)
        for (b in data) {
            val v = b.toInt() and 0xFF
            for (i in 7 downTo 0) bits.add((v shr i) and 1)
        }
        val capBits = ver.dataCw * 8
        val term = minOf(4, capBits - bits.size)
        repeat(term) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val out = ArrayList<Int>()
        var i = 0
        while (i < bits.size) {
            var byte = 0
            for (bit in bits.subList(i, minOf(i + 8, bits.size))) byte = (byte shl 1) or bit
            out.add(byte)
            i += 8
        }
        val pad = intArrayOf(0xEC, 0x11)
        var pi = 0
        while (out.size < ver.dataCw) {
            out.add(pad[pi % 2])
            pi++
        }
        val blocks: List<List<Int>> = if (ver.blocks == 1) {
            listOf(out)
        } else {
            val per = ver.dataCw / ver.blocks
            (0 until ver.blocks).map { out.subList(it * per, (it + 1) * per) }
        }
        val ecBlocks = blocks.map { rsRemainder(it.toIntArray(), ver.ecPerBlock) }
        val result = ArrayList<Int>()
        val maxLen = blocks.maxOf { it.size }
        for (k in 0 until maxLen) for (b in blocks) if (k < b.size) result.add(b[k])
        for (k in 0 until ver.ecPerBlock) for (e in ecBlocks) result.add(e[k])
        return result.toIntArray()
    }

    /**
     * Text ko QR matrix me badlo. Returns Array<BooleanArray> (true = dark),
     * ya null agar text 62 UTF-8 bytes se lambi ho.
     */
    fun makeQr(text: String): Array<BooleanArray>? {
        val data = text.toByteArray(Charsets.UTF_8)
        val version = pickVersion(data.size) ?: return null
        val ver = versions[version]!!
        val size = ver.size
        val codewords = encodeData(data, version)
        val m = Array(size) { arrayOfNulls<Int>(size) }

        fun finder(r: Int, c: Int) {
            for (dr in -1..7) for (dc in -1..7) {
                val rr = r + dr
                val cc = c + dc
                if (rr in 0 until size && cc in 0 until size) {
                    m[rr][cc] = when {
                        dr in listOf(-1, 7) || dc in listOf(-1, 7) -> 0
                        dr in listOf(0, 6) || dc in listOf(0, 6) -> 1
                        else -> if (dr in 2..4 && dc in 2..4) 1 else 0
                    }
                }
            }
        }
        finder(0, 0)
        finder(0, size - 7)
        finder(size - 7, 0)
        for (k in 8 until size - 8) {
            m[6][k] = if (k % 2 == 0) 1 else 0
            m[k][6] = if (k % 2 == 0) 1 else 0
        }
        for (r in ver.align) for (c in ver.align) {
            if (m[r][c] != null) continue
            for (dr in -2..2) for (dc in -2..2) {
                m[r + dr][c + dc] = if (maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1) 1 else 0
            }
        }
        m[size - 8][8] = 1 // dark module
        // format info areas reserve karo (-1 = reserved, data nahi)
        for (k in 0 until 9) {
            if (m[8][k] == null) m[8][k] = -1
            if (m[k][8] == null) m[k][8] = -1
        }
        for (k in 0 until 8) {
            if (m[8][size - 1 - k] == null) m[8][size - 1 - k] = -1
            if (m[size - 1 - k][8] == null) m[size - 1 - k][8] = -1
        }
        // data placement, zigzag, mask 0: (r+c)%2==0
        val bits = ArrayList<Int>()
        for (cw in codewords) for (k in 7 downTo 0) bits.add((cw shr k) and 1)
        var bitIdx = 0
        var upward = true
        var col = size - 1
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (size - 1 downTo 0) else (0 until size)
            for (r in rows) for (cc in listOf(col, col - 1)) {
                if (m[r][cc] == null) {
                    var bit = if (bitIdx < bits.size) bits[bitIdx] else 0
                    bitIdx++
                    if ((r + cc) % 2 == 0) bit = bit xor 1
                    m[r][cc] = bit
                }
            }
            upward = !upward
            col -= 2
        }
        // format info: EC M (00), mask 0 (000), BCH, XOR 0x5412.
        // MSB pehle: positions (8,0)..(8,5),(8,7),(8,8),(7,8),(5,8)..(0,8)
        // hold bits 14..0. Second copy: col 8 rows size-1..size-8,
        // phir row 8 cols size-7..size-1.
        var rem = 0
        val gen = 0x537
        for (k in 14 downTo 10) {
            if ((rem shr k) and 1 == 1) rem = rem xor (gen shl (k - 10))
        }
        val fmt = rem xor 0x5412
        val pos1 = ArrayList<Pair<Int, Int>>()
        for (k in 0 until 6) pos1.add(Pair(8, k))
        pos1.add(Pair(8, 7)); pos1.add(Pair(8, 8)); pos1.add(Pair(7, 8))
        for (k in listOf(5, 4, 3, 2, 1, 0)) pos1.add(Pair(k, 8))
        val pos2 = ArrayList<Pair<Int, Int>>()
        for (k in 0 until 8) pos2.add(Pair(size - 1 - k, 8))
        for (k in 0 until 7) pos2.add(Pair(8, size - 7 + k))
        for (idx in 0 until 15) {
            val bit = (fmt shr (14 - idx)) and 1
            val (r1, c1) = pos1[idx]
            m[r1][c1] = bit
            val (r2, c2) = pos2[idx]
            m[r2][c2] = bit
        }
        return Array(size) { r ->
            BooleanArray(size) { c ->
                val v = m[r][c]
                v != null && v != 0 && v != -1
            }
        }
    }
}
