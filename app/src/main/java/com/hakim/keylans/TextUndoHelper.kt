package com.hakim.keylans

import android.view.inputmethod.InputConnection

/**
 * Riwayat Undo / Redo ringan di sisi KeylansIME (dibatasi MAX_HISTORY langkah agar hemat memori).
 * Fallback ke InputConnection.performContextMenuAction(android.R.id.undo / redo) bila stack kosong.
 */
class TextUndoHelper {

    sealed class EditOp {
        data class Insert(val text: String) : EditOp()
        data class Delete(val deletedText: String) : EditOp()
    }

    private val undoStack = ArrayDeque<EditOp>()
    private val redoStack = ArrayDeque<EditOp>()

    fun recordInsert(text: String) {
        if (text.isEmpty()) return
        redoStack.clear()
        val last = undoStack.lastOrNull()
        // Gabungkan ketikan karakter huruf biasa menjadi satu kelompok agar Undo terasa alami
        if (last is EditOp.Insert && text.length == 1 && text[0].isLetterOrDigit() &&
            last.text.isNotEmpty() && last.text.last().isLetterOrDigit() &&
            last.text.length < MAX_GROUP_LEN
        ) {
            undoStack[undoStack.lastIndex] = EditOp.Insert(last.text + text)
        } else {
            pushUndo(EditOp.Insert(text))
        }
    }

    fun recordDelete(deletedText: String) {
        if (deletedText.isEmpty()) return
        redoStack.clear()
        pushUndo(EditOp.Delete(deletedText))
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo(ic: InputConnection): Boolean {
        val op = undoStack.removeLastOrNull()
        if (op == null) {
            return ic.performContextMenuAction(android.R.id.undo)
        }
        return when (op) {
            is EditOp.Insert -> {
                val before = ic.getTextBeforeCursor(op.text.length, 0)?.toString().orEmpty()
                if (before == op.text) {
                    val ok = ic.deleteSurroundingText(op.text.length, 0)
                    if (ok) redoStack.addLast(op)
                    ok
                } else {
                    // Kursor sudah berpindah: coba undo bawaan sistem
                    ic.performContextMenuAction(android.R.id.undo)
                }
            }
            is EditOp.Delete -> {
                val ok = ic.commitText(op.deletedText, 1)
                if (ok) redoStack.addLast(op)
                ok
            }
        }
    }

    fun redo(ic: InputConnection): Boolean {
        val op = redoStack.removeLastOrNull()
        if (op == null) {
            return ic.performContextMenuAction(android.R.id.redo)
        }
        return when (op) {
            is EditOp.Insert -> {
                val ok = ic.commitText(op.text, 1)
                if (ok) pushUndo(op)
                ok
            }
            is EditOp.Delete -> {
                val before = ic.getTextBeforeCursor(op.deletedText.length, 0)?.toString().orEmpty()
                if (before == op.deletedText) {
                    val ok = ic.deleteSurroundingText(op.deletedText.length, 0)
                    if (ok) pushUndo(op)
                    ok
                } else {
                    ic.performContextMenuAction(android.R.id.redo)
                }
            }
        }
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    private fun pushUndo(op: EditOp) {
        if (undoStack.size >= MAX_HISTORY) {
            undoStack.removeFirst()
        }
        undoStack.addLast(op)
    }

    companion object {
        private const val MAX_HISTORY = 50
        private const val MAX_GROUP_LEN = 24
    }
}
