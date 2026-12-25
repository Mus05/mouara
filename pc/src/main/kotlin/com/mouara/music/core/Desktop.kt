package com.mouara.music.core

import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI

/** Windows shell helpers: clipboard, opening links and folders. */
object Desktop {
    fun copy(text: String) {
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
    }

    fun paste(): String = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
    }.getOrNull().orEmpty()

    fun open(url: String) {
        runCatching { java.awt.Desktop.getDesktop().browse(URI(url)) }
    }

    fun openFile(f: File) {
        runCatching { java.awt.Desktop.getDesktop().open(f) }
    }

    /** Opens Explorer with the file selected. */
    fun reveal(f: File) {
        runCatching { ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() }
            .onFailure { openFile(f.parentFile) }
    }
}

/** Native Windows open/save dialogs. Call from a background or UI coroutine; they block until closed. */
object FileDialogs {
    private fun dialog(title: String, mode: Int, name: String?, ext: String?): File? {
        val d = java.awt.FileDialog(null as java.awt.Frame?, title, mode)
        if (name != null) d.file = name else if (ext != null) d.file = "*.$ext"
        d.isVisible = true
        val f = d.file ?: return null
        return File(d.directory, f)
    }

    fun open(title: String, ext: String? = null): File? = dialog(title, java.awt.FileDialog.LOAD, null, ext)
    fun save(title: String, name: String): File? = dialog(title, java.awt.FileDialog.SAVE, name, null)
}
