package com.yexclsv.wm2k

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/**
 * Owns the user's ROM.
 *
 * Nothing is bundled with the APK. The user picks their own cartridge image, we
 * verify it against the SHA1 the recompiled game was built from, and only then
 * copy it into app-private storage. An unverified file never reaches the engine,
 * because the recompiled code addresses the ROM's data by absolute offset.
 */
object RomStore {

    /** WWF WrestleMania 2000 (USA) retail cartridge. */
    const val EXPECTED_SHA1 = "442d417a52ed672ca1a47e7261a5414debb1e27a"

    private fun romDir(ctx: Context) = File(ctx.filesDir, "rom")

    fun romFile(ctx: Context): File = File(romDir(ctx), "wm2k.z64")

    fun hasRom(ctx: Context): Boolean = romFile(ctx).isFile && romFile(ctx).length() > 0

    data class Result(
        val ok: Boolean,
        val sha1: String,
        val bytes: Long,
        val error: String? = null,
    )

    /**
     * Streams [uri] into app storage while hashing it, so a 32 MB import never has
     * to sit in memory. The file only appears at its final path once it verifies.
     */
    fun import(ctx: Context, uri: Uri): Result {
        val dir = romDir(ctx)
        if (!dir.isDirectory && !dir.mkdirs()) {
            return Result(false, "", 0, "Could not create the ROM folder.")
        }
        val temp = File(dir, "wm2k.z64.part")
        temp.delete()

        var bytes = 0L
        val digest = MessageDigest.getInstance("SHA-1")

        try {
            val input = ctx.contentResolver.openInputStream(uri)
                ?: return Result(false, "", 0, "That file could not be opened. Try another file manager.")

            input.use { stream ->
                temp.outputStream().buffered(1 shl 20).use { out ->
                    val buffer = ByteArray(1 shl 20)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                        bytes += read
                    }
                }
            }
        } catch (e: SecurityException) {
            temp.delete()
            return Result(false, "", bytes, "No permission to read that file.")
        } catch (e: Exception) {
            temp.delete()
            return Result(false, "", bytes, e.message ?: "Import failed.")
        }

        val sha1 = digest.digest().joinToString("") { "%02x".format(it) }

        if (sha1 != EXPECTED_SHA1) {
            temp.delete()
            val hint = if (bytes == 0L) {
                "The file was empty."
            } else if (bytes % 1024 != 0L) {
                "The file looks like a byte-swapped dump. Convert it to big-endian .z64 first."
            } else {
                "This is not the USA retail cartridge. The fan-made \"V1.2\" hack and other regions are not supported."
            }
            return Result(false, sha1, bytes, hint)
        }

        val target = romFile(ctx)
        target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            return Result(false, sha1, bytes, "Could not store the ROM.")
        }
        return Result(true, sha1, bytes)
    }

    /** Re-verifies the stored copy, so a half-written file can't reach the engine. */
    fun storedSha1(ctx: Context): String? {
        val file = romFile(ctx)
        if (!file.isFile) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-1")
            file.inputStream().buffered(1 shl 20).use { stream ->
                val buffer = ByteArray(1 shl 20)
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            null
        }
    }
}
