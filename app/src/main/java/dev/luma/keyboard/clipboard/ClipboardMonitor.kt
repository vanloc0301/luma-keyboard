package dev.luma.keyboard.clipboard

import android.Manifest
import android.content.*
import android.database.ContentObserver
import android.content.pm.PackageManager
import android.os.*
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Observes new copies only while the user enabled history and a non-sensitive editor is active. */
class ClipboardMonitor(private val context: Context,private val history: ClipboardHistory,
    private val onPrimaryClipChanged: ()->Unit,private val allowed: ()->Boolean) : AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val mutex=Mutex()
    private val manager=context.getSystemService(ClipboardManager::class.java)
    private var listening=false
    private var screenshots=false
    private var since=System.currentTimeMillis()/1000
    private var lastImage=""
    private val listener=ClipboardManager.OnPrimaryClipChangedListener {
        onPrimaryClipChanged()
        if(allowed()) {
            val clip=runCatching { manager.primaryClip }.getOrNull()
            if(clip!=null)scope.launch { mutex.withLock { if(allowed())runCatching { history.capture(clip) } } }
        }
    }
    private val observer=object: ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if(!allowed())return
            scope.launch { mutex.withLock {
                if(!allowed())return@withLock
                runCatching {
                    val collection=MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val pathColumn=if(Build.VERSION.SDK_INT>=29)MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
                    context.contentResolver.query(collection,arrayOf(MediaStore.Images.Media._ID,pathColumn,MediaStore.Images.Media.MIME_TYPE,MediaStore.Images.Media.DATE_ADDED),"${MediaStore.Images.Media.DATE_ADDED} >= ?",arrayOf(since.toString()),"${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor ->
                        if(cursor.moveToFirst()) {
                            val id=cursor.getString(0);val path=cursor.getString(1).orEmpty()
                            if(path.contains("screenshot",true) && id!=lastImage && allowed()) { lastImage=id;history.addImage(ContentUris.withAppendedId(collection,id.toLong()),cursor.getString(2) ?: "image/png") }
                        }
                    }
                }
            } }
        }
    }
    fun update(enabled: Boolean,captureScreenshots: Boolean,watchPaste: Boolean) {
        val observe=enabled || watchPaste
        if(observe!=listening) { if(observe)manager.addPrimaryClipChangedListener(listener)else manager.removePrimaryClipChangedListener(listener);listening=observe }
        val permission=if(Build.VERSION.SDK_INT>=33)Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        val imageAccess=ContextCompat.checkSelfPermission(context,permission)==PackageManager.PERMISSION_GRANTED || (Build.VERSION.SDK_INT>=34 && ContextCompat.checkSelfPermission(context,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)==PackageManager.PERMISSION_GRANTED)
        val capture=enabled && captureScreenshots && imageAccess
        if(capture!=screenshots) {
            if(capture) { since=System.currentTimeMillis()/1000;context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,true,observer) }else context.contentResolver.unregisterContentObserver(observer)
            screenshots=capture
        }
    }
    override fun close() { if(listening)manager.removePrimaryClipChangedListener(listener);if(screenshots)context.contentResolver.unregisterContentObserver(observer);scope.cancel() }
}
