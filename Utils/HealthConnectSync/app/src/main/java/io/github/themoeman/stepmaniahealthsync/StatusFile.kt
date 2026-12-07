package io.github.themoeman.stepmaniahealthsync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

/**
 * Writes HealthSync-status.json into the folder the user picked, so the
 * result of the last sync can be checked from a PC without the phone.
 * StepMania ignores files at the top of LocalProfiles (it only looks at
 * the profile folders), so the file doesn't affect the game.
 */
object StatusFile {
    const val NAME = "HealthSync-status.json"

    fun write(context: Context, treeUri: Uri, json: String) {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)

        // Reuse the existing file, so there's always exactly one.
        var target: Uri? = null
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        resolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == NAME) {
                    target = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0))
                    break
                }
            }
        }
        val uri = target ?: DocumentsContract.createDocument(
            resolver,
            DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId),
            "application/json",
            NAME,
        ) ?: throw IOException("the folder doesn't allow creating files")

        // "wt" truncates; not every provider supports it, so fall back to "w".
        val out = try {
            resolver.openOutputStream(uri, "wt")
        } catch (e: Exception) {
            null
        } ?: resolver.openOutputStream(uri, "w") ?: throw IOException("couldn't open $NAME for writing")
        out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
    }
}
