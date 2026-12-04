package dev.exact.canvas

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/** Export a captured source through the temporary write grant returned by the system picker. */
internal object SaveFile {
    fun intent(name: String, text: Boolean): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            // A provider can append its MIME's default suffix when it does not know the suggested one.
            ?: if (text && extension.isEmpty()) "text/plain" else "application/octet-stream"
        putExtra(Intent.EXTRA_TITLE, name)
    }

    fun chosen(code: Int, data: Intent?): Uri? {
        val uri = data?.data ?: return null
        return uri.takeIf {
            code == Activity.RESULT_OK && it.scheme == ContentResolver.SCHEME_CONTENT &&
                (data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
        }
    }

    fun refused(reason: String): String = JSONObject().put("error", reason).toString()

    fun show(activity: Activity, id: Int, name: String, text: Boolean) {
        val app = activity.applicationContext
        val main = Handler(Looper.getMainLooper())
        Extensions.start(intent(name, text), failed = {
            Exact.answer(id, refused("could not open the system save picker"))
        }) { code, data ->
            if (code != Activity.RESULT_OK) {
                Exact.answer(id, null)
                return@start
            }
            val uri = chosen(code, data)
            if (uri == null) {
                Exact.answer(id, refused("the system picker did not grant a writable document"))
                return@start
            }
            Exact.takeSaveFile(id, text) { source ->
                if (source == null) {
                    Exact.answer(id, refused("the export is no longer open"))
                    return@takeSaveFile
                }
                try {
                    Thread({
                        val result = try {
                            source.use {
                                if (!DocumentsContract.isDocumentUri(app, uri) ||
                                    app.checkUriPermission(uri, Process.myPid(), Process.myUid(),
                                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED
                                ) throw SecurityException("no temporary document grant")
                                val saved = write(app.contentResolver, uri, name, source)
                                JSONObject().put("name", saved).toString()
                            }
                        } catch (_: Exception) {
                            refused("could not write the chosen document")
                        }
                        main.post { Exact.answer(id, result) }
                    }, "exact-file-export").start()
                } catch (_: RuntimeException) {
                    runCatching { source.close() }
                    Exact.answer(id, refused("could not start the export writer"))
                }
            }
        }
    }

    internal fun write(resolver: ContentResolver, uri: Uri, name: String, source: InputStream): String {
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("no output stream")
        stream.use { source.copyTo(it) }
        return FilePicker.displayName(resolver, uri, name)
            .takeUnless { it.any(Char::isISOControl) } ?: name
    }
}
