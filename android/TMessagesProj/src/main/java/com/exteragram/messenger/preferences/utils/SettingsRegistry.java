package com.exteragram.messenger.preferences.utils;

import androidx.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

public class SettingsRegistry {
    public static final String SHRUG_MAN = "🤷";
    public static final String deeplinkPrefix = "exteraPlugin";
    public static final String deeplinkPluginIdQueryKey = "id";
    public static final String deeplinkSettingQueryKey = "s";

    private static SettingsRegistry instance;
    private final Map<String, Class<? extends BaseFragment>> aliases = new HashMap<>();

    public static SettingsRegistry getInstance() {
        if (instance == null) {
            instance = new SettingsRegistry();
        }
        return instance;
    }

    public static boolean markAsNewFeature(String alias) {
        return false;
    }

    public void onSettingNotFound(BaseFragment fragment) {
        if (fragment != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, "Setting not found").show();
        }
    }

    @Nullable
    public String getFirstSettingLink(Class<?> cls, Object item) {
        return null;
    }

    public boolean isNew(String alias) {
        return false;
    }

    public void markAsSeen(String alias) {
    }

    @Nullable
    public String getLink(String alias) {
        return null;
    }

    @Nullable
    public BaseFragment createFragment(String alias) {
        return null;
    }

    public List<String> getSearchAliases() {
        return Collections.emptyList();
    }

    public void register(String alias, Class<? extends BaseFragment> cls) {
        if (alias != null && cls != null) {
            aliases.put(alias, cls);
        }
    }

    public Class<? extends BaseFragment> getFragmentClass(String alias) {
        return aliases.get(alias);
    }

    public boolean hasLink(String alias) {
        return aliases.containsKey(alias);
    }

    public static String getSettingLink(String alias) {
        return "tg://pg?s=" + alias;
    }

    public void openSetting(BaseFragment fragment, String alias) {
    }

    public static class LinkItem {
        public final String alias;
        public final int iconRes;
        public final String title;

        public LinkItem(String alias, int iconRes, String title) {
            this.alias = alias;
            this.iconRes = iconRes;
            this.title = title;
        }
    }

    public static final class SettingsCategory {
        public final String key;
        public SettingsCategory(String key) {
            this.key = key;
        }
    }
}
