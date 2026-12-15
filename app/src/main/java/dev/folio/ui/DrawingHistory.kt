package dev.folio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlin.math.*

// Keep only the affected rectangle. Swapping it with the canvas is its own inverse.
private class Patch(val area: Rect, val pixels: IntArray) {
    fun swap(image: Bitmap, scratch: IntArray) {
        val w = area.width()
        val h = area.height()
        image.getPixels(scratch,0,w,area.left,area.top,w,h)
        image.setPixels(pixels,0,w,area.left,area.top,w,h)
        scratch.copyInto(pixels, endIndex = pixels.size)
    }
}

class DrawingState : ViewModel() {
    var image by mutableStateOf<Bitmap?>(null)
        private set
    var revision by mutableIntStateOf(0)
    var working by mutableStateOf(false)
        private set
    var touching by mutableStateOf(false)
    private val undo = mutableStateListOf<Patch>()
    private val redo = mutableStateListOf<Patch>()
    private var truncated by mutableStateOf(false)
    val dirty get() = undo.isNotEmpty() || truncated
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    private lateinit var scratch: IntArray
    private val bounds = Rect()

    suspend fun load(path: String?) {
        if (image != null) return
        val bitmap = withContext(Dispatchers.IO) {
            if (path == null) Bitmap.createBitmap(994,1400,Bitmap.Config.ARGB_8888)
            else BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inMutable = true })
        } ?: return
        scratch = IntArray(bitmap.width * bitmap.height)
        image = bitmap
    }

    fun begin() {
        val b = checkNotNull(image)
        bounds.setEmpty()
        b.getPixels(scratch,0,b.width,0,0,b.width,b.height)
    }

    fun include(x: Float, y: Float, radius: Float) {
        bounds.union(floor(x-radius).toInt(),floor(y-radius).toInt(),
            ceil(x+radius).toInt(),ceil(y+radius).toInt())
    }

    fun rollback() {
        val b = checkNotNull(image)
        b.setPixels(scratch,0,b.width,0,0,b.width,b.height)
        revision++
    }

    fun commit() {
        val b = checkNotNull(image)
        if (!bounds.intersect(0,0,b.width,b.height)) return
        val w = bounds.width()
        val pixels = IntArray(w*bounds.height())
        for (row in 0 until bounds.height()) {
            val start = (row+bounds.top)*b.width+bounds.left
            scratch.copyInto(pixels,row*w,start,start+w)
        }
        redo.clear()
        undo.add(Patch(Rect(bounds), pixels))
        while (undo.size > 80 || undo.sumOf { it.pixels.size } > 8*1024*1024) {
            undo.removeAt(0)
            truncated = true
        }
        revision++
    }

    fun step(forward: Boolean) {
        val from = if (forward) redo else undo
        val to = if (forward) undo else redo
        if (working || touching || from.isEmpty()) return
        val patch = from.removeAt(from.lastIndex)
        patch.swap(checkNotNull(image), scratch)
        to.add(patch)
        revision++
    }

    fun clear() {
        val b = checkNotNull(image)
        begin()
        bounds.set(0,0,b.width,b.height)
        b.eraseColor(0)
        commit()
    }

    fun fill(x: Int, y: Int, paint: Int) {
        val b = checkNotNull(image)
        val w = b.width
        val h = b.height
        if (x !in 0 until w || y !in 0 until h || b.getPixel(x,y) == paint) return
        begin()
        working = true
        viewModelScope.launch {
            try {
                val pixels = withContext(Dispatchers.Default) {
                    val result = scratch.copyOf()
                    val queue = IntArray(result.size)
                    val target = result[y*w+x]
                    var head = 0
                    var tail = 0
                    fun visit(index: Int) {
                        if (result[index] == target) {
                            result[index] = paint
                            queue[tail++] = index
                        }
                    }
                    visit(y*w+x)
                    while (head < tail) {
                        val p = queue[head++]
                        val col = p % w
                        val row = p / w
                        bounds.union(col,row,col+1,row+1)
                        if (col > 0) visit(p-1)
                        if (col+1 < w) visit(p+1)
                        if (row > 0) visit(p-w)
                        if (row+1 < h) visit(p+w)
                    }
                    result
                }
                b.setPixels(pixels,0,w,0,0,w,h)
                commit()
            } finally { working = false }
        }
    }
}
