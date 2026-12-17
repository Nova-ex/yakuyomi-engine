package li.joye.yakuyomi.engine

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetManager
import android.database.Cursor
import android.graphics.Typeface
import android.net.Uri
import android.util.Log

/**
 * Bundled engine fonts (Noto Sans Arabic SemiBold, SIL OFL 1.1).
 * Automatically initialized on app startup via [EngineFontInitProvider], and can also be
 * initialized explicitly via [init] for callers that bypass manifest merging.
 */
object EngineFonts {
    const val ARABIC_FONT_ASSET: String = "fonts/NotoSansArabic-SemiBold.ttf"
    private const val TAG = "EngineFonts"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cachedArabic: Typeface? = null

    @Volatile
    private var arabicLoadAttempted: Boolean = false

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext ?: context
        }
    }

    /** Loads and caches the bundled Arabic [Typeface] from engine assets, or null if unavailable. */
    fun arabicTypeface(assets: AssetManager? = appContext?.assets): Typeface? {
        cachedArabic?.let { return it }
        if (assets == null) return null
        if (arabicLoadAttempted) return cachedArabic
        return synchronized(this) {
            cachedArabic?.let { return@synchronized it }
            if (arabicLoadAttempted) return@synchronized cachedArabic
            arabicLoadAttempted = true
            cachedArabic = runCatching {
                Typeface.createFromAsset(assets, ARABIC_FONT_ASSET)
            }.onFailure {
                Log.w(TAG, "Failed to load bundled Arabic font ($ARABIC_FONT_ASSET)", it)
            }.getOrNull()
            cachedArabic
        }
    }
}

/**
 * Zero-permission startup hook that captures the application [Context] so [EngineFonts]
 * can load bundled fonts from engine assets even when callers pass `tf = null` to [Renderer.render].
 */
class EngineFontInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { EngineFonts.init(it) }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
