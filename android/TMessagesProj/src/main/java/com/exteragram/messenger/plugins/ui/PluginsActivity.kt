/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import com.exteragram.messenger.editor
import com.exteragram.messenger.pinnedPlugins
import com.exteragram.messenger.plugins.Plugin
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.catalog.ui.PluginRepositoriesActivity
import com.exteragram.messenger.plugins.ui.components.EmptyPluginsView
import com.exteragram.messenger.plugins.ui.components.PluginCell
import com.exteragram.messenger.plugins.ui.components.PluginCellDelegate
import com.exteragram.messenger.plugins.utils.PluginsWatchdog
import com.exteragram.messenger.pluginsEngine
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.utils.text.LocaleUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MediaDataController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.ColoredImageSpan
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.ScaleStateListAnimator
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed
import org.telegram.ui.ProfileActivity
import org.telegram.ui.Stories.recorder.ButtonWithCounterView
import org.telegram.utils.glass.source.GlassSourceColor
import android.widget.FrameLayout
import me.vkryl.android.animator.BoolAnimator
import me.vkryl.android.animator.FactorAnimator

class PluginsActivity : BasePreferencesActivity(), NotificationCenter.NotificationCenterDelegate {
    private var searching = false
    private var query: String? = null
    private var searchItem: ActionBarMenuItem? = null
    private var addFileItem: ActionBarMenuItem? = null
    private var infoItem: ActionBarMenuItem? = null
    private var emptyView: EmptyPluginsView? = null
    private var isSwitchingEngineState = false
    private var catalogButton: ProfileActivity.Button2? = null
    private var catalogButtonScrollShown = true
    private var catalogButtonInset = 0
    private val catalogButtonVisibility = BoolAnimator(
        0,
        FactorAnimator.Target { _, _, _, _ -> updateCatalogButtonPosition() },
        CubicBezierInterpolator.EASE_OUT_QUINT,
        380,
        true,
    )

    override fun createView(context: Context): View {
        val contentView = super.createView(context)

        searchItem = actionBar.menu
            .addItem(0, R.drawable.outline_header_search)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(object :
                ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                override fun onSearchExpand() {
                    searching = true
                    listView.adapter.update(true)
                    listView.scrollToPosition(0)
                    addFileItem?.visibility = View.GONE
                    infoItem?.visibility = View.GONE
                    updateCatalogButton(true)
                }

                override fun onSearchCollapse() {
                    searching = false
                    query = null
                    listView.adapter.update(true)
                    listView.scrollToPosition(0)
                    addFileItem?.visibility = if (pluginsEngine) View.VISIBLE else View.GONE
                    infoItem?.visibility = View.VISIBLE
                    catalogButtonScrollShown = true
                    updateCatalogButton(true)
                }

                override fun onTextChanged(editText: EditText) {
                    query = editText.text.toString()
                    listView.adapter.update(true)
                    listView.scrollToPosition(0)
                }
            })
        searchItem?.setSearchPaddingStart(7)
        searchItem?.setSearchFieldHint(LocaleController.getString(R.string.Search))
        AndroidUtilities.updateViewVisibilityAnimated(
            searchItem,
            pluginsEngine && PluginsController.getInstance().plugins.isNotEmpty(),
            0.5f,
            false,
        )

        addFileItem = actionBar.menu.addItem(2, R.drawable.msg_add)
        addFileItem?.contentDescription = if (isRussianUi()) "Установить из файла" else "Install from file"
        addFileItem?.visibility = if (pluginsEngine) View.VISIBLE else View.GONE
        addFileItem?.setOnClickListener { openLocalPluginPicker() }

        infoItem = actionBar.menu.addItem(1, R.drawable.msg_info)
        infoItem?.setOnClickListener { presentFragment(PluginsInfoActivity()) }

        val catalogText = SpannableStringBuilder("C " + LocaleController.getString(R.string.PluginCatalog)).apply {
            setSpan(ColoredImageSpan(R.drawable.settings_business), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val blurSource = GlassSourceColor().apply {
            color = getThemedColor(Theme.key_windowBackgroundWhite)
        }
        catalogButton = ProfileActivity.Button2(context).apply {
            background = BlurredBackgroundDrawableViewFactory(blurSource)
                .create(this, BlurredBackgroundColorProviderThemed(resourceProvider, Theme.key_windowBackgroundWhite))
                .setPadding(dp(8f))
                .setRadius(dp(22f).toFloat())
            ScaleStateListAnimator.apply(this, .02f, 1.2f)
            addView(
                ButtonWithCounterView(context, resourceProvider).apply {
                    setUseWrapContent(true)
                    setPadding(dp(16f), 0, dp(16f), 0)
                    setRoundRadius(19)
                    setText(catalogText, false)
                    stateListAnimator = null
                },
                LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER),
            )
            setOnClickListener { openCatalog() }
        }
        (contentView as? FrameLayout)?.addView(
            catalogButton,
            LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, CATALOG_BUTTON_HEIGHT.toInt(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL),
        )
        updateCatalogButton(false)
        updateCatalogButtonPosition()

        listView.setOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    AndroidUtilities.hideKeyboard(parentActivity.currentFocus)
                }
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) {
                    catalogButtonScrollShown = dy < 0
                }
                updateCatalogButton(true)
            }
        })

        fragmentView = contentView
        return contentView
    }

    override fun getTitle(): String = LocaleController.getString(R.string.Plugins)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (!searching) {
            items.add(
                UItem.asRippleCheck(
                    0,
                    LocaleController.getString(R.string.EnablePluginsEngine)
                ).setChecked(pluginsEngine)
            )
        }
        if (!pluginsEngine) {
            return
        }

        val plugins = HashMap(PluginsController.getInstance().plugins)

        var space = UItem.asSpace(AndroidUtilities.dp(8f))
        space.transparent = true
        items.add(space)

        if (searching && !TextUtils.isEmpty(query)) {
            plugins.values.removeIf { plugin ->
                !plugin.getName().lowercase().contains(query!!.lowercase())
            }
        }

        val builtInGid = if (!searching && PluginsController.getInstance().isDefaultPluginBuiltIn(GID_PLUGIN_ID)) {
            plugins.remove(GID_PLUGIN_ID)
        } else {
            null
        }
        if (builtInGid != null) {
            items.add(UItem.asHeader(if (isRussianUi()) "Встроенные" else "Built-in"))
            items.add(createPluginItem(builtInGid))
            val gap = UItem.asSpace(AndroidUtilities.dp(8f))
            gap.transparent = true
            items.add(gap)
        }

        if (plugins.isEmpty() && builtInGid == null) {
            if (emptyView == null) {
                emptyView = EmptyPluginsView(context, resourceProvider)
            }
            val localEmptyView = emptyView ?: return

            if (searching) {
                if (localEmptyView.tag == null || localEmptyView.tag as Int != 1) {
                    MediaDataController.getInstance(UserConfig.selectedAccount)
                        .setPlaceholderImage(
                            localEmptyView.backupImageView,
                            "AnimatedEmojies",
                            "\uD83D\uDD0E",
                            "100_100"
                        )
                    localEmptyView.setTitle(null)
                    localEmptyView.setText(LocaleController.getString(R.string.PluginsNotFound))
                    localEmptyView.setButton(null, null)
                    localEmptyView.tag = 1
                }
            } else {
                if (localEmptyView.tag == null || localEmptyView.tag as Int != 2) {
                    MediaDataController.getInstance(UserConfig.selectedAccount)
                        .setPlaceholderImage(
                            localEmptyView.backupImageView,
                            "AnimatedEmojies",
                            "\uD83D\uDCC2",
                            "100_100"
                        )
                    localEmptyView.setTitle(LocaleController.getString(R.string.PluginsEmptyTitle))
                    localEmptyView.setText(LocaleUtils.formatWithUsernames(LocaleController.getString(R.string.PluginsEmptyInfo)))
                    localEmptyView.setButton(LocaleController.getString(R.string.PluginCatalogOpen), ::openCatalog)
                    localEmptyView.tag = 2
                }
            }

            items.add(
                UItem.asFullscreenCustom(
                    localEmptyView,
                    AndroidUtilities.dp((74 * if (searching) 2 else 1).toFloat()),
                    true
                ).setTransparent(true)
            )
        } else if (plugins.isNotEmpty()) {
            if (pinnedPlugins.isNotEmpty()) {
                for (id in pinnedPlugins) {
                    if (plugins.containsKey(id)) {
                        val plugin = plugins[id] ?: continue
                        items.add(createPluginItem(plugin))
                        items.add(UItem.asSpace(AndroidUtilities.dp(8f)))
                    }
                }
            }

            val pluginsList = ArrayList(plugins.values)
            pluginsList.sortWith(Comparator.comparing(Plugin::getName))

            for (plugin in pluginsList) {
                if (PluginsController.isPluginPinned(plugin.getId())) {
                    continue
                }
                items.add(createPluginItem(plugin))
                items.add(UItem.asSpace(AndroidUtilities.dp(8f)))
            }
        }

        space = UItem.asSpace(AndroidUtilities.dp(if (searching || plugins.isEmpty()) 4f else CATALOG_BUTTON_HEIGHT - 8f))
        space.transparent = true
        items.add(space)
    }

    private fun createPluginItem(plugin: Plugin): UItem {
        return PluginCell.Factory.asPlugin(plugin, object : PluginCellDelegate {
            override fun sharePlugin() {
                PluginsController.getInstance().getPluginEngine(plugin.getId())
                    ?.sharePlugin(plugin.getId())
            }

            override fun openInExternalApp() {
                PluginsController.getInstance().getPluginEngine(plugin.getId())
                    ?.openInExternalApp(plugin.getId())
            }

            override fun deletePlugin() {
                if (plugin.isNotResponding()) {
                    PluginsWatchdog.showNotRespondingAlert(plugin)
                    return
                }

                val builder = AlertDialog.Builder(parentActivity, resourceProvider)
                    .setTitle(LocaleController.getString(R.string.PluginDelete))
                    .setMessage(
                        AndroidUtilities.replaceTags(
                            LocaleController.formatString(
                                R.string.PluginDeleteInfo,
                                plugin.getName()
                            )
                        )
                    )
                    .setPositiveButton(LocaleController.getString(R.string.Delete)) { _: DialogInterface?, _: Int ->
                        PluginsController.getInstance().deletePlugin(plugin.getId()) { error ->
                            AndroidUtilities.runOnUIThread {
                                if (fragmentView == null || parentActivity == null) {
                                    return@runOnUIThread
                                }
                                listView.adapter.update(true)
                                if (error != null) {
                                    BulletinFactory.of(this@PluginsActivity)
                                        .createSimpleBulletin(R.raw.error, error).show()
                                }
                            }
                        }
                    }
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)

                val dialog = builder.create()
                dialog.show()
                val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView
                button?.setTextColor(Theme.getColor(Theme.key_text_RedBold))
            }

            override fun togglePlugin(view: View) {
                if (plugin.isNotResponding()) {
                    PluginsWatchdog.showNotRespondingAlert(plugin)
                    return
                }

                val cell = view as PluginCell
                val targetValue = !plugin.isEnabled()
                PluginsController.getInstance()
                    .setPluginEnabled(plugin.getId(), targetValue) { error ->
                        AndroidUtilities.runOnUIThread {
                            if (fragmentView == null || parentActivity == null) {
                                return@runOnUIThread
                            }
                            if (error != null) {
                                BulletinFactory.of(this@PluginsActivity)
                                    .createSimpleBulletin(
                                        R.raw.error,
                                        LocaleController.formatString(
                                            if (targetValue) R.string.PluginEnableError else R.string.PluginDisableError,
                                            plugin.getName(),
                                        ),
                                        LocaleUtils.createCopySpan(this@PluginsActivity),
                                    ) {
                                        if (AndroidUtilities.addToClipboard(error)) {
                                            BulletinFactory.of(this@PluginsActivity)
                                                .createCopyBulletin(LocaleController.getString(R.string.TextCopied))
                                                .show()
                                        }
                                    }
                                    .show()
                            } else {
                                cell.setChecked(targetValue, true)
                            }
                        }
                    }
            }

            override fun openPluginSettings() {
                PluginsController.openPluginSettings(plugin.getId())
            }

            override fun pinPlugin(view: View) {
                val isPinned = PluginsController.isPluginPinned(plugin.getId())
                PluginsController.setPluginPinned(plugin.getId(), !isPinned)
                (view as PluginCell).setPinned(!isPinned)
                listView.adapter.update(true)
                listView.smoothScrollToPosition(0)
            }

            override fun canOpenInExternalApp(): Boolean {
                val engine = PluginsController.getInstance().getPluginEngine(plugin.getId())
                return engine != null && engine.canOpenInExternalApp()
            }
        })
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.viewType == UniversalAdapter.VIEW_TYPE_CHECKRIPPLE) {
            togglePluginsEngine(view, item)
        }
    }

    private fun togglePluginsEngine(view: View, item: UItem) {
        if (isSwitchingEngineState) {
            return
        }
        isSwitchingEngineState = true

        pluginsEngine = !pluginsEngine
        editor.putBoolean("pluginsEngine", pluginsEngine).apply()

        val textCheckCell = view as TextCheckCell
        textCheckCell.isChecked = pluginsEngine.also { item.checked = it }
        textCheckCell.setBackgroundColorAnimated(
            pluginsEngine,
            Theme.getColor(if (pluginsEngine) Theme.key_windowBackgroundChecked else Theme.key_windowBackgroundUnchecked),
        )

        val onDone = Runnable {
            AndroidUtilities.runOnUIThread {
                if (fragmentView == null || parentActivity == null) {
                    return@runOnUIThread
                }
                if (searching) {
                    actionBar.closeSearchField()
                }
                AndroidUtilities.updateViewVisibilityAnimated(
                    searchItem,
                    pluginsEngine && PluginsController.getInstance().plugins.isNotEmpty(),
                    0.5f,
                    true,
                )
                AndroidUtilities.updateViewVisibilityAnimated(
                    addFileItem,
                    pluginsEngine,
                    0.5f,
                    true,
                )
                updateCatalogButton(true)
                listView.adapter.update(true)
                isSwitchingEngineState = false
            }
        }

        if (pluginsEngine) {
            PluginsController.getInstance().init(onDone)
        } else {
            PluginsController.getInstance().shutdown(onDone)
        }
    }

    private fun hasCatalogButton(): Boolean =
        pluginsEngine && !searching && PluginsController.getInstance().plugins.isNotEmpty()

    private fun updateCatalogButton(animated: Boolean) {
        catalogButtonVisibility.setValue(
            hasCatalogButton() && (catalogButtonScrollShown || !listView.canScrollVertically(1)),
            animated,
        )
    }

    private fun updateCatalogButtonPosition() {
        val button = catalogButton ?: return
        val factor = catalogButtonVisibility.floatValue
        button.translationY = -catalogButtonInset + dp(CATALOG_BUTTON_HEIGHT) * (1f - factor)
        button.alpha = factor
        button.visibility = if (factor > 0f) View.VISIBLE else View.INVISIBLE
    }

    override fun onInsets(left: Int, top: Int, right: Int, bottom: Int) {
        catalogButtonInset = bottom
        updateCatalogButtonPosition()
        super.onInsets(left, top, right, bottom)
    }

    private fun openCatalog() {
        presentFragment(PluginRepositoriesActivity())
    }

    private fun isRussianUi(): Boolean {
        val lang = LocaleController.getInstance().currentLocale?.language ?: return false
        return lang == "ru" || lang == "be" || lang == "uk" || lang == "kk"
    }

    private fun openLocalPluginPicker() {
        val activity = parentActivity ?: return
        if (!pluginsEngine) {
            return
        }
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            activity.startActivityForResult(intent, REQUEST_CODE_INSTALL_PLUGIN_FILE)
        } catch (t: Throwable) {
            BulletinFactory.of(this)
                .createSimpleBulletin(
                    R.raw.error,
                    if (isRussianUi()) "Не удалось открыть выбор файла" else "Failed to open file picker",
                )
                .show()
        }
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_CODE_INSTALL_PLUGIN_FILE) {
            super.onActivityResultFragment(requestCode, resultCode, data)
            return
        }
        if (resultCode != Activity.RESULT_OK) {
            return
        }
        val uri = data?.data ?: return
        val activity = parentActivity ?: return
        val cr = activity.contentResolver
        org.telegram.messenger.Utilities.pluginsQueue.postRunnable {
            try {
                var displayName: String? = null
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            displayName = cursor.getString(idx)
                        }
                    }
                }
                val rawName = (displayName ?: uri.lastPathSegment ?: "plugin.elyx")
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val lower = rawName.lowercase(Locale.US)
                val validExt = lower.endsWith(".plugin") || lower.endsWith(".elyx") || lower.endsWith(".eaf")
                if (!validExt) {
                    AndroidUtilities.runOnUIThread {
                        if (fragmentView != null) {
                            BulletinFactory.of(this)
                                .createSimpleBulletin(
                                    R.raw.error,
                                    if (isRussianUi()) "Выберите файл .plugin, .elyx или .eaf" else "Select a .plugin, .elyx, or .eaf file",
                                )
                                .show()
                        }
                    }
                    return@postRunnable
                }
                val rootDir = File(activity.cacheDir, "local_plugins").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                rootDir.listFiles()?.forEach { old ->
                    if (old.isFile && old.lastModified() < cutoff) {
                        old.delete()
                    }
                }
                val rootCanonical = rootDir.canonicalPath + File.separator
                val ext = when {
                    lower.endsWith(".elyx") -> ".elyx"
                    lower.endsWith(".eaf") -> ".eaf"
                    else -> ".plugin"
                }
                val destFile = File.createTempFile("import_", ext, rootDir)
                if (!destFile.canonicalPath.startsWith(rootCanonical)) {
                    destFile.delete()
                    throw SecurityException("Invalid plugin filename")
                }
                var total = 0L
                val buffer = ByteArray(8192)
                try {
                    cr.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_LOCAL_PLUGIN_BYTES) {
                                    output.flush()
                                    destFile.delete()
                                    AndroidUtilities.runOnUIThread {
                                        if (fragmentView != null) {
                                            BulletinFactory.of(this)
                                                .createSimpleBulletin(
                                                    R.raw.error,
                                                    if (isRussianUi()) "Файл слишком большой (макс. 25 МБ)" else "File is too large (max 25 MB)",
                                                )
                                                .show()
                                        }
                                    }
                                    return@postRunnable
                                }
                                output.write(buffer, 0, read)
                            }
                        }
                    } ?: throw IllegalStateException("Cannot open input stream")
                } catch (e: Throwable) {
                    destFile.delete()
                    throw e
                }

                if (total <= 0L) {
                    destFile.delete()
                    throw IllegalStateException("Empty plugin file")
                }

                AndroidUtilities.runOnUIThread {
                    if (fragmentView != null && parentActivity != null) {
                        PluginsController.getInstance().showInstallDialog(this, destFile.absolutePath)
                    } else {
                        destFile.delete()
                    }
                }
            } catch (t: Throwable) {
                org.telegram.messenger.FileLog.e("Failed to import local plugin file", t)
                AndroidUtilities.runOnUIThread {
                    if (fragmentView != null) {
                        BulletinFactory.of(this)
                            .createSimpleBulletin(
                                R.raw.error,
                                if (isRussianUi()) "Не удалось импортировать файл плагина" else "Failed to import plugin file",
                            )
                            .show()
                    }
                }
            }
        }
    }

    override fun onFragmentCreate(): Boolean {
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated)
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.reloadInterface)
        NotificationCenter.getGlobalInstance()
            .addObserver(this, NotificationCenter.pluginIsNotResponding)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        NotificationCenter.getGlobalInstance()
            .removeObserver(this, NotificationCenter.pluginsUpdated)
        NotificationCenter.getGlobalInstance()
            .removeObserver(this, NotificationCenter.reloadInterface)
        NotificationCenter.getGlobalInstance()
            .removeObserver(this, NotificationCenter.pluginIsNotResponding)
        super.onFragmentDestroy()
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        when (id) {
            NotificationCenter.pluginsUpdated -> {
                AndroidUtilities.updateViewVisibilityAnimated(
                    searchItem,
                    pluginsEngine && PluginsController.getInstance().plugins.isNotEmpty(),
                    0.5f,
                    true,
                )
                AndroidUtilities.updateViewVisibilityAnimated(
                    addFileItem,
                    pluginsEngine,
                    0.5f,
                    true,
                )
                updateCatalogButton(true)
                listView.adapter.update(true)
            }

            NotificationCenter.reloadInterface -> listView.invalidateViews()
            NotificationCenter.pluginIsNotResponding -> listView.adapter.update(true)
        }
    }

    override fun onBackPressed(invoked: Boolean): Boolean {
        if (searching) {
            if (invoked) {
                actionBar.closeSearchField()
            }
            return false
        }
        return super.onBackPressed(invoked)
    }

    companion object {
        private const val CATALOG_BUTTON_HEIGHT = 60f
        private const val REQUEST_CODE_INSTALL_PLUGIN_FILE = 0x5047
        private const val MAX_LOCAL_PLUGIN_BYTES = 25L * 1024L * 1024L
        private const val GID_PLUGIN_ID = "scam_base_writer"
    }
}
