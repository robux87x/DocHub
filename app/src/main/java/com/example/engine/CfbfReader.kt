package com.example.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin reader for Microsoft OLE2 Compound File Binary Format (CFBF),
 * used by legacy .doc (Word 97-2003), .xls (BIFF8), and .ppt files.
 */
class CfbfReader(private val data: ByteArray) {

    data class DirEntry(
        val index: Int,
        val name: String,
        val objectType: Int, // 1=storage, 2=stream, 5=root
        val startSector: Int,
        val size: Long
    )

    private val sectorSize: Int
    private val miniSectorSize: Int
    private val miniStreamCutoffSize: Int
    private val fat: IntArray
    private val miniFat: IntArray
    private val directory: List<DirEntry>
    private val miniStreamData: ByteArray

    companion object {
        private val OLE_MAGIC = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
        )
        private const val END_OF_CHAIN = -2
        private const val FREE_SECT = -1

        fun isCfbf(bytes: ByteArray): Boolean {
            if (bytes.size < 512) return false
            for (i in OLE_MAGIC.indices) {
                if (bytes[i] != OLE_MAGIC[i]) return false
            }
            return true
        }
    }

    init {
        require(isCfbf(data)) { "Tệp không đúng định dạng OLE2 Compound Binary." }
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val majorVersion = buf.getShort(0x1A).toInt() and 0xFFFF
        val sectorShift = buf.getShort(0x1E).toInt() and 0xFFFF
        val miniSectorShift = buf.getShort(0x20).toInt() and 0xFFFF
        sectorSize = 1 shl sectorShift
        miniSectorSize = 1 shl miniSectorShift

        val numFatSectors = buf.getInt(0x2C)
        val firstDirSector = buf.getInt(0x30)
        miniStreamCutoffSize = buf.getInt(0x38).takeIf { it > 0 } ?: 4096
        val firstMiniFatSector = buf.getInt(0x3C)
        val numMiniFatSectors = buf.getInt(0x40)
        val firstDifatSector = buf.getInt(0x44)
        val numDifatSectors = buf.getInt(0x48)

        // Read DIFAT entries (first 109 in header)
        val fatSectorIds = ArrayList<Int>(numFatSectors.coerceAtLeast(16))
        for (i in 0 until 109) {
            val secId = buf.getInt(0x4C + i * 4)
            if (secId >= 0) fatSectorIds.add(secId)
        }
        var difatSec = firstDifatSector
        var difatVisited = 0
        while (difatSec >= 0 && difatSec != END_OF_CHAIN && difatVisited < numDifatSectors.coerceAtLeast(128)) {
            val offset = sectorOffset(difatSec)
            if (offset < 0 || offset + sectorSize > data.size) break
            val entriesPerSec = (sectorSize / 4) - 1
            for (i in 0 until entriesPerSec) {
                val secId = buf.getInt(offset + i * 4)
                if (secId >= 0) fatSectorIds.add(secId)
            }
            difatSec = buf.getInt(offset + entriesPerSec * 4)
            difatVisited++
        }

        // Build FAT table
        val fatList = ArrayList<Int>()
        for (secId in fatSectorIds) {
            val offset = sectorOffset(secId)
            if (offset < 0 || offset + sectorSize > data.size) continue
            val count = sectorSize / 4
            for (i in 0 until count) {
                fatList.add(buf.getInt(offset + i * 4))
            }
        }
        fat = fatList.toIntArray()

        // Read Directory stream
        val dirBytes = readSectorChain(firstDirSector, -1L)
        val entries = ArrayList<DirEntry>()
        val dirBuf = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)
        val totalEntries = dirBytes.size / 128
        for (idx in 0 until totalEntries) {
            val base = idx * 128
            val nameLen = dirBuf.getShort(base + 0x40).toInt() and 0xFFFF
            val objType = dirBytes[base + 0x42].toInt() and 0xFF
            if (objType == 0) continue
            val validLen = (nameLen - 2).coerceIn(0, 62)
            val name = if (validLen > 0) {
                String(dirBytes, base, validLen, Charsets.UTF_16LE)
            } else ""
            val startSec = dirBuf.getInt(base + 0x74)
            val size = if (majorVersion >= 4) {
                dirBuf.getLong(base + 0x78)
            } else {
                dirBuf.getInt(base + 0x78).toLong() and 0xFFFFFFFFL
            }
            entries.add(DirEntry(idx, name, objType, startSec, size))
        }
        directory = entries

        // Read MiniFAT
        val miniFatBytes = if (firstMiniFatSector >= 0 && numMiniFatSectors > 0) {
            readSectorChain(firstMiniFatSector, -1L)
        } else ByteArray(0)
        val miniBuf = ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN)
        val miniCount = miniFatBytes.size / 4
        miniFat = IntArray(miniCount) { miniBuf.getInt(it * 4) }

        // Read root mini stream container
        val root = directory.firstOrNull { it.objectType == 5 }
        miniStreamData = if (root != null && root.startSector >= 0 && root.size > 0) {
            readSectorChain(root.startSector, root.size)
        } else ByteArray(0)
    }

    private fun sectorOffset(sectorId: Int): Int {
        if (sectorId < 0) return -1
        return (sectorId + 1) * sectorSize
    }

    private fun readSectorChain(startSector: Int, expectedSize: Long): ByteArray {
        if (startSector < 0 || startSector == END_OF_CHAIN || startSector == FREE_SECT) {
            return ByteArray(0)
        }
        val out = ByteArrayOutputStream()
        val visited = HashSet<Int>()
        var current = startSector
        var remaining = if (expectedSize >= 0) expectedSize else Long.MAX_VALUE
        while (current >= 0 && current != END_OF_CHAIN && current != FREE_SECT && visited.add(current)) {
            val off = sectorOffset(current)
            if (off < 0 || off >= data.size) break
            val avail = (data.size - off).coerceAtMost(sectorSize)
            val toRead = if (remaining < avail) remaining.toInt() else avail
            if (toRead <= 0) break
            out.write(data, off, toRead)
            remaining -= toRead
            if (remaining <= 0) break
            current = if (current < fat.size) fat[current] else END_OF_CHAIN
        }
        return out.toByteArray()
    }

    private fun readMiniChain(startMiniSector: Int, expectedSize: Long): ByteArray {
        if (startMiniSector < 0 || miniStreamData.isEmpty() || expectedSize <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream()
        val visited = HashSet<Int>()
        var current = startMiniSector
        var remaining = expectedSize
        while (current >= 0 && current != END_OF_CHAIN && current != FREE_SECT && visited.add(current)) {
            val off = current * miniSectorSize
            if (off < 0 || off >= miniStreamData.size) break
            val avail = (miniStreamData.size - off).coerceAtMost(miniSectorSize)
            val toRead = if (remaining < avail) remaining.toInt() else avail
            if (toRead <= 0) break
            out.write(miniStreamData, off, toRead)
            remaining -= toRead
            if (remaining <= 0) break
            current = if (current < miniFat.size) miniFat[current] else END_OF_CHAIN
        }
        return out.toByteArray()
    }

    fun getStream(name: String): ByteArray? {
        val entry = directory.firstOrNull {
            it.objectType == 2 && it.name.equals(name, ignoreCase = true)
        } ?: return null
        return if (entry.size < miniStreamCutoffSize && entry.size > 0 && miniStreamData.isNotEmpty()) {
            readMiniChain(entry.startSector, entry.size)
        } else {
            readSectorChain(entry.startSector, entry.size)
        }
    }

    fun listStreams(): List<String> = directory.filter { it.objectType == 2 }.map { it.name }
}
