package com.desarrollodroide.pagekeeper.ui.bookmarkeditor

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.desarrollodroide.pagekeeper.ComposeSetup
import com.desarrollodroide.pagekeeper.helpers.ThemeManager
import com.desarrollodroide.model.Bookmark
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class BookmarkEditorActivity : ComponentActivity() {

    private val bookmarkViewModel: BookmarkViewModel by viewModel()

    // The editor used to call ShioriTheme directly, which defaults to dynamic colour and the
    // system's dark mode. So it took its palette from the wallpaper and ignored the theme the user
    // had chosen in settings: the same app, a different colour scheme, depending on which screen
    // you were looking at. ComposeSetup is what MainActivity uses.
    private val themeManager: ThemeManager by inject()

    companion object {
        const val EXTRA_MODE = "extra_mode"

        fun createManualIntent(context: Context): Intent {
            return Intent(context, BookmarkEditorActivity::class.java).apply {
                putExtra(EXTRA_MODE, BookmarkEditorType.ADD_MANUALLY.name)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Same as MainActivity. targetSdk 35 makes edge to edge mandatory anyway, so the only
        // question is whether the app knows it: without this the system bars still overlap the
        // content but the theme's bar colours are never applied.
        enableEdgeToEdge()


        var sharedUrl = ""
        var title = ""
        intent?.let { intent ->
            if (intent.action == Intent.ACTION_SEND) {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                sharedUrl = sharedLinkUrl(sharedText)
                title = sharedBookmarkTitle(
                    extraTitle = intent.getStringExtra(Intent.EXTRA_TITLE),
                    extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                    url = sharedUrl,
                    sharedText = sharedText,
                )
            } else {
                Toast.makeText(this, "Invalid shared link", Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }

        lifecycleScope.launch {
            if (sharedUrl.isNotEmpty()) {

                bookmarkViewModel.awaitDefaults()
                if (bookmarkViewModel.autoAddBookmark && isPlausibleBookmarkUrl(sharedUrl)) {
                    // Closing the activity ends the view model's scope, and the save with it.
                    if (bookmarkViewModel.autoAddBookmark(sharedUrl, title).await()) {
                        Toast.makeText(this@BookmarkEditorActivity, "Bookmark saved", Toast.LENGTH_LONG).show()
                        finish()
                    } else {
                        Toast.makeText(this@BookmarkEditorActivity, bookmarkViewModel.saveErrorMessage, Toast.LENGTH_LONG).show()
                        setupBookmarkEditor(BookmarkEditorType.ADD, sharedUrl, title)
                    }
                } else {
                    setupBookmarkEditor(BookmarkEditorType.ADD, sharedUrl, title)
                }
            } else {
                Toast.makeText(this@BookmarkEditorActivity, "No shared URL found", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun setupBookmarkEditor(type: BookmarkEditorType, url: String, title: String) {
        setContent {
            ComposeSetup(themeManager = themeManager) {
                // Was inverseOnSurface, which is a text colour, not a background one. It tinted
                // the whole screen lavender and matched nothing else in the app.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    BookmarkEditorScreen(
                        pageTitle = if (type == BookmarkEditorType.ADD_MANUALLY) "Add a link" else "Save to Shiori",
                        bookmarkEditorType = type,
                        bookmark = Bookmark(
                            url = url,
                            title = title,
                            tags = emptyList(),
                        ),
                        onBack = { finish() },
                    )
                }
            }
        }
    }

}
