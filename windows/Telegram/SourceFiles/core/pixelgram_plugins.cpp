#include "core/pixelgram_plugins.h"

#include "apiwrap.h"
#include "core/application.h"
#include "data/data_peer.h"
#include "data/data_session.h"
#include "history/history.h"
#include "history/history_item.h"
#include "main/main_session.h"
#include "settings/pixelgram_settings.h"
#include "ui/toast/toast.h"
#include "window/window_controller.h"
#include "window/window_session_controller.h"

#include <QtCore/QDateTime>
#include <QtCore/QDir>
#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QJsonArray>
#include <QtCore/QJsonDocument>
#include <QtCore/QJsonObject>
#include <QtCore/QProcess>
#include <QtCore/QProcessEnvironment>
#include <QtCore/QRegularExpression>
#include <QtCore/QStandardPaths>

#include <algorithm>
#include <map>
#include <set>

namespace PixelGram {
namespace {

constexpr auto kMaxLogLines = 200;
constexpr auto kWorkerCallTimeoutMs = 1500;
constexpr auto kSendHookTimeoutMs = 450;

// Embedded cross-platform Python host worker (exteraGram / PixelGram compatible shim)
const char kWorkerPyPart1[] = R"PGPY(
import sys, os, json, traceback, importlib.util, importlib.machinery, types, re, time, math, base64, threading

# Ensure UTF-8 stdio on Windows
try:
    sys.stdin.reconfigure(encoding="utf-8", errors="replace")
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

_PENDING_ACTIONS = []
_PLUGIN_SETTINGS = {}
_LOADED_PLUGINS = {}
_PLUGIN_META = {}

def _emit_log(msg):
    try:
        sys.stderr.write(f"[PixelGramPlugins] {msg}\n")
        sys.stderr.flush()
    except Exception:
        pass

# ---- Compatibility Shims (exteraGram / Android PixelGram API) ----
class HookStrategy:
    DEFAULT = "DEFAULT"
    CANCEL = "CANCEL"
    MODIFY = "MODIFY"
    MODIFY_FINAL = "MODIFY_FINAL"

class HookResult:
    def __init__(self, strategy=HookStrategy.DEFAULT, params=None):
        self.strategy = strategy
        self.params = params

class _SettingBase:
    def __init__(self, stype, key="", text="", subtext="", default=None, items=None):
        self.type = stype
        self.key = key
        self.text = text
        self.subtext = subtext
        self.default = default
        self.items = items or []

    def to_dict(self, current_values):
        val = current_values.get(self.key, self.default) if self.key else self.default
        return {
            "type": self.type,
            "key": self.key,
            "text": str(self.text or ""),
            "subtext": str(self.subtext or ""),
            "default": self.default,
            "value": val,
            "items": [str(x) for x in self.items],
        }

def Header(text=""):
    return _SettingBase("header", text=text)

def Divider(text=""):
    return _SettingBase("divider", text=text)

def Text(text="", icon=None, accent=False, on_click=None, **kwargs):
    return _SettingBase("text", text=text, subtext=kwargs.get("subtext", ""))

def Switch(key="", text="", default=False, subtext="", icon=None, on_change=None, **kwargs):
    return _SettingBase("switch", key=key, text=text, subtext=subtext, default=bool(default))

def Input(key="", text="", default="", subtext="", icon=None, on_change=None, **kwargs):
    return _SettingBase("input", key=key, text=text, subtext=subtext, default=str(default))

def Selector(key="", text="", default=0, items=None, icon=None, on_change=None, **kwargs):
    return _SettingBase("selector", key=key, text=text, default=int(default), items=items or [])

class BasePlugin:
    def __init__(self):
        self.id = ""
        self._hooks_send = False
        self._hooks_incoming = False

    def on_plugin_load(self):
        pass

    def on_plugin_unload(self):
        pass

    def create_settings(self):
        return []

    def get_setting(self, key, default=None):
        return _PLUGIN_SETTINGS.get(self.id, {}).get(key, default)

    def set_setting(self, key, value):
        _PLUGIN_SETTINGS.setdefault(self.id, {})[key] = value

    def log(self, msg):
        _emit_log(f"[{self.id}] {msg}")

    def add_on_send_message_hook(self, priority=0):
        self._hooks_send = True

    def add_on_receive_message_hook(self, priority=0):
        self._hooks_incoming = True

    def add_hook(self, name, **kwargs):
        if "send" in str(name).lower():
            self._hooks_send = True
        else:
            self._hooks_incoming = True

class _ParamsObj:
    def __init__(self, data):
        self._data = dict(data)
        self.message = data.get("text", "")
        self.peer = data.get("peer_id", 0)
        self.peer_title = data.get("peer_title", "")
        self.replyToMsg = data.get("reply_to_msg_id", 0)

    def __getattr__(self, name):
        return self._data.get(name, None)

def _send_message(params):
    if isinstance(params, dict):
        peer = int(params.get("peer", params.get("peer_id", 0)) or 0)
        msg = str(params.get("message", params.get("text", "")))
        if msg:
            _PENDING_ACTIONS.append({"type": "send", "peer_id": peer, "text": msg})

def _show_toast(text):
    _PENDING_ACTIONS.append({"type": "toast", "text": str(text)})

def _install_shims():
    # Metaclass-backed stub class factory: supports subclassing (class Foo(JavaClass):),
    # arbitrary *args/**kwargs construction, chained attributes, iteration, indexing,
    # context managers, and decorators without TypeError on Desktop.
    class _CompatStubMeta(type):
        def __getattr__(cls, item):
            if item.startswith("__") and item.endswith("__"):
                raise AttributeError(item)
            return _make_stub_class(f"{cls.__name__}.{item}")

    class _CompatStub(metaclass=_CompatStubMeta):
        def __init__(self, *args, **kwargs):
            pass
        def __getattr__(self, item):
            if item.startswith("__") and item.endswith("__"):
                raise AttributeError(item)
            return _make_stub_class(f"{type(self).__name__}.{item}")
        def __call__(self, *args, **kwargs):
            if len(args) == 1 and callable(args[0]) and not kwargs:
                return args[0]
            return _CompatStub()
        def __getitem__(self, key):
            return _CompatStub()
        def __setitem__(self, key, val):
            pass
        def __enter__(self):
            return self
        def __exit__(self, *a):
            return False
        def __bool__(self):
            return False
        def __iter__(self):
            return iter(())
        def __len__(self):
            return 0
        def __int__(self):
            return 0
        def __float__(self):
            return 0.0
        def __str__(self):
            return ""
        def __repr__(self):
            return f"<DesktopCompatStub {type(self).__name__}>"

    _STUB_CACHE = {}
    def _make_stub_class(name):
        cls = _STUB_CACHE.get(name)
        if cls is None:
            cls = _CompatStubMeta(name, (_CompatStub,), {})
            _STUB_CACHE[name] = cls
        return cls

    def _SafeProxy(name="Proxy"):
        return _make_stub_class(name)()

    class _CompatModule(types.ModuleType):
        def __getattr__(self, item):
            if item.startswith("__") and item.endswith("__"):
                raise AttributeError(item)
            return _make_stub_class(f"{self.__name__}.{item}")

    class _AndroidCompatFinder:
        _PREFIXES = (
            "java", "javax", "android", "androidx", "kotlin",
            "org.telegram", "com.exteragram", "de.robv", "chaquo",
            "com.google.android", "mandre_lib",
        )
        def find_spec(self, fullname, path=None, target=None):
            for pfx in self._PREFIXES:
                if fullname == pfx or fullname.startswith(pfx + "."):
                    return importlib.machinery.ModuleSpec(fullname, self)
            return None
        def create_module(self, spec):
            mod = _CompatModule(spec.name)
            mod.__path__ = []
            return mod
        def exec_module(self, module):
            pass

    if not any(isinstance(f, _AndroidCompatFinder) for f in sys.meta_path):
        sys.meta_path.append(_AndroidCompatFinder())

    class MenuItemType:
        MESSAGE_CONTEXT_MENU = "MESSAGE_CONTEXT_MENU"
        DRAWER_MENU = "DRAWER_MENU"
        CHAT_ACTION_MENU = "CHAT_ACTION_MENU"
        PROFILE_ACTION_MENU = "PROFILE_ACTION_MENU"

    class MenuItemData:
        def __init__(self, **kwargs):
            self.__dict__.update(kwargs)

    class AppEvent:
        START = "START"
        STOP = "STOP"
        PAUSE = "PAUSE"
        RESUME = "RESUME"

    class BulletinHelper:
        @staticmethod
        def show_info(msg, *a, **kw):
            _show_toast(str(msg))
        @staticmethod
        def show_success(msg, *a, **kw):
            _show_toast(str(msg))
        @staticmethod
        def show_error(msg, *a, **kw):
            _show_toast(str(msg))
        @staticmethod
        def show_copied(msg="Copied", *a, **kw):
            _show_toast(str(msg))
        @staticmethod
        def show_with_button(msg, *a, **kw):
            _show_toast(str(msg))
        @staticmethod
        def show_with_icon(msg, *a, **kw):
            _show_toast(str(msg))

    class AlertDialogBuilder:
        def __init__(self, *a, **kw):
            self._title = ""
            self._msg = ""
        def set_title(self, t):
            self._title = str(t); return self
        def set_message(self, m):
            self._msg = str(m); return self
        def set_positive_button(self, *a, **kw): return self
        def set_negative_button(self, *a, **kw): return self
        def show(self):
            txt = f"{self._title}: {self._msg}".strip(": ")
            if txt: _show_toast(txt)
            return self

    def Slider(key="", text="", default=0, min_value=0, max_value=100, **kwargs):
        return _SettingBase("input", key=key, text=text, subtext=kwargs.get("subtext", ""), default=str(default))

    # Extend BasePlugin with common Android exteraGram helper methods
    BasePlugin.add_menu_item = lambda self, *a, **kw: None
    BasePlugin.remove_menu_item = lambda self, *a, **kw: None
    BasePlugin.hook_method = lambda self, *a, **kw: _SafeProxy("hook")
    BasePlugin.hook_all_methods = lambda self, *a, **kw: []
    BasePlugin.unhook_method = lambda self, *a, **kw: None
    BasePlugin.add_on_update_hook = lambda self, *a, **kw: setattr(self, "_hooks_incoming", True)

    m_base = _CompatModule("base_plugin")
    m_base.BasePlugin = BasePlugin
    m_base.HookResult = HookResult
    m_base.HookStrategy = HookStrategy
    m_base.MethodHook = _CompatStub
    m_base.XposedHook = _CompatStub
    m_base.MenuItemData = MenuItemData
    m_base.MenuItemType = MenuItemType
    m_base.AppEvent = AppEvent
    sys.modules["base_plugin"] = m_base
)PGPY";

const char kWorkerPyPart2[] = R"PGPY(
    m_hook = _CompatModule("hook_utils")
    m_hook.HookResult = HookResult
    m_hook.HookStrategy = HookStrategy
    m_hook.MethodHook = _CompatStub
    m_hook.find_class = lambda name: _SafeProxy(f"Class<{name}>")
    m_hook.get_private_field = lambda obj, name: getattr(obj, name, None)
    m_hook.set_private_field = lambda obj, name, val: setattr(obj, name, val) if hasattr(obj, "__dict__") else None
    sys.modules["hook_utils"] = m_hook

    m_ui = _CompatModule("ui")
    m_ui_settings = _CompatModule("ui.settings")
    m_ui_settings.Header = Header
    m_ui_settings.Divider = Divider
    m_ui_settings.Text = Text
    m_ui_settings.Switch = Switch
    m_ui_settings.Input = Input
    m_ui_settings.EditText = Input
    m_ui_settings.Selector = Selector
    m_ui_settings.Slider = Slider
    m_ui_bulletin = _CompatModule("ui.bulletin")
    m_ui_bulletin.BulletinHelper = BulletinHelper
    m_ui_alert = _CompatModule("ui.alert")
    m_ui_alert.AlertDialogBuilder = AlertDialogBuilder
    m_ui.settings = m_ui_settings
    m_ui.bulletin = m_ui_bulletin
    m_ui.alert = m_ui_alert
    sys.modules["ui"] = m_ui
    sys.modules["ui.settings"] = m_ui_settings
    sys.modules["ui.bulletin"] = m_ui_bulletin
    sys.modules["ui.alert"] = m_ui_alert

    def _run_on_queue_impl(fn, *a, **kw):
        if not callable(fn):
            return None
        delay_ms = 0
        if "delay" in kw:
            try: delay_ms = int(kw["delay"])
            except Exception: delay_ms = 0
        def _runner():
            try:
                if delay_ms > 0:
                    time.sleep(delay_ms / 1000.0)
                fn()
            except Exception:
                _emit_log(f"Async queue error:\n{traceback.format_exc()}")
        t = threading.Thread(target=_runner, daemon=True)
        t.start()
        return t

    class _LocaleObj:
        def getLanguage(self):
            return os.environ.get("PG_LOCALE", "ru")

    class _LocaleController:
        @staticmethod
        def getInstance():
            return _LocaleController()
        def getCurrentLocale(self):
            return _LocaleObj()

    def _jclass_impl(name):
        if str(name) == "org.telegram.messenger.LocaleController":
            return _LocaleController
        return _make_stub_class(str(name))

    m_java = _CompatModule("java")
    m_java.jclass = _jclass_impl
    m_java.dynamic_proxy = lambda *a, **kw: _CompatStub
    sys.modules["java"] = m_java

    m_client = _CompatModule("client_utils")
    m_client.send_message = _send_message
    m_client.edit_message = lambda *a, **kw: None
    m_client.delete_messages = lambda *a, **kw: None
    m_client.show_toast = _show_toast
    m_client.run_on_queue = _run_on_queue_impl
    m_client.send_request = lambda *a, **kw: None
    m_client.RequestCallback = lambda fn: fn
    m_client.get_last_fragment = lambda: _SafeProxy("LastFragment")
    m_client.get_messages_controller = lambda: _SafeProxy("MessagesController")
    m_client.get_user_config = lambda: _SafeProxy("UserConfig")
    m_client.get_account_instance = lambda: _SafeProxy("AccountInstance")
    m_client.get_connections_manager = lambda: _SafeProxy("ConnectionsManager")
    m_client.get_send_messages_helper = lambda: _SafeProxy("SendMessagesHelper")
    sys.modules["client_utils"] = m_client

    m_android = _CompatModule("android_utils")
    m_android.log = _emit_log
    m_android.run_on_ui_thread = lambda fn, *a, **kw: fn() if callable(fn) else None
    m_android.OnClickListener = lambda fn: fn
    m_android.R = _SafeProxy("R")
    sys.modules["android_utils"] = m_android

    m_md = _CompatModule("markdown_utils")
    m_md.parse_markdown = lambda text: types.SimpleNamespace(text=str(text), entities=[])
    sys.modules["markdown_utils"] = m_md

_install_shims()

def _parse_header_meta(path):
    meta = {
        "id": os.path.splitext(os.path.basename(path))[0],
        "name": os.path.splitext(os.path.basename(path))[0],
        "version": "1.0.0",
        "author": "Community",
        "description": "",
        "icon_spec": "",
        "icon_color": "#5B6CE2",
        "categories": [],
        "compatibility": "desktop",
    }
    try:
        import ast as _ast
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            src = f.read(131072)
        mapping = {
            "__id__": "id",
            "__name__": "name",
            "__version__": "version",
            "__author__": "author",
            "__description__": "description",
            "__icon__": "icon_spec",
            "__icon_color__": "icon_color",
        }
        try:
            tree = _ast.parse(src)
            for node in tree.body:
                if isinstance(node, _ast.Assign):
                    for tgt in node.targets:
                        if isinstance(tgt, _ast.Name):
                            if tgt.id in mapping and isinstance(node.value, _ast.Constant) and isinstance(node.value.value, str):
                                v = node.value.value.strip()
                                if v:
                                    meta[mapping[tgt.id]] = v
                            elif tgt.id in ("__category__", "__categories__"):
                                if isinstance(node.value, _ast.Constant) and isinstance(node.value.value, str):
                                    meta["categories"] = [c.strip().lower() for c in node.value.value.split(",") if c.strip()]
                                elif isinstance(node.value, (_ast.List, _ast.Tuple)):
                                    meta["categories"] = [e.value.strip().lower() for e in node.value.elts if isinstance(e, _ast.Constant) and isinstance(e.value, str) and e.value.strip()]
        except Exception:
            for field, key in mapping.items():
                m = re.search(rf'^{field}\s*=\s*["\']([^"\']*)["\']', src, re.MULTILINE)
                if m and m.group(1).strip():
                    meta[key] = m.group(1).strip()
        if "java." in src or "org.telegram." in src or "android.widget" in src or "android.view" in src:
            meta["compatibility"] = "partial"
    except Exception:
        pass
    return meta

def _unload_plugin(pid):
    inst = _LOADED_PLUGINS.pop(pid, None)
    if inst is not None:
        try:
            inst.on_plugin_unload()
        except Exception:
            _emit_log(f"Unload error in {pid}:\n{traceback.format_exc()}")

def _load_plugin(path, enabled):
    meta = _parse_header_meta(path)
    pid = meta["id"]
    info = {
        "id": pid,
        "name": meta["name"],
        "version": meta["version"],
        "author": meta["author"],
        "description": meta["description"],
        "file_path": path,
        "icon_spec": meta["icon_spec"],
        "icon_color": meta["icon_color"],
        "categories": meta["categories"],
        "compatibility": meta["compatibility"],
        "enabled": bool(enabled),
        "loaded": False,
        "error": "",
        "settings": [],
    }
    _unload_plugin(pid)
    if not enabled:
        _PLUGIN_META[pid] = info
        return info

    try:
        mod_name = f"pg_plugin_{re.sub(r'[^a-zA-Z0-9_]', '_', pid)}"
        loader = importlib.machinery.SourceFileLoader(mod_name, path)
        spec = importlib.util.spec_from_loader(mod_name, loader)
        mod = importlib.util.module_from_spec(spec)
        loader.exec_module(mod)

        plugin_cls = None
        for attr in dir(mod):
            obj = getattr(mod, attr)
            if isinstance(obj, type) and issubclass(obj, BasePlugin) and obj is not BasePlugin:
                plugin_cls = obj
                break
        if plugin_cls is None:
            raise RuntimeError("No BasePlugin subclass found in .plugin file")

        inst = plugin_cls()
        inst.id = pid
        if hasattr(inst, "on_send_message_hook"):
            inst._hooks_send = True
        if hasattr(inst, "on_receive_message_hook") or hasattr(inst, "on_update_hook"):
            inst._hooks_incoming = True
        inst.on_plugin_load()
        _LOADED_PLUGINS[pid] = inst
        info["loaded"] = True

        # Extract settings schema
        cur_vals = _PLUGIN_SETTINGS.setdefault(pid, {})
        raw_settings = inst.create_settings() or []
        out_settings = []
        for item in raw_settings:
            if isinstance(item, _SettingBase):
                if item.key and item.key not in cur_vals and item.default is not None:
                    cur_vals[item.key] = item.default
                out_settings.append(item.to_dict(cur_vals))
        info["settings"] = out_settings
    except Exception as ex:
        info["error"] = f"{type(ex).__name__}: {ex}"
        info["compatibility"] = "error"
        _emit_log(f"Load failed for {pid}: {info['error']}\n{traceback.format_exc()}")

    _PLUGIN_META[pid] = info
    return info

def _handle_request(req):
    global _PENDING_ACTIONS
    _PENDING_ACTIONS = []
    cmd = req.get("cmd", "")

    if cmd == "ping":
        return {"ok": True, "python": sys.version.split()[0]}

    if cmd == "scan":
        installed_dir = req.get("installed_dir", "")
        enabled_ids = set(req.get("enabled_ids", []))
        saved_settings = req.get("settings", {})
        if isinstance(saved_settings, dict):
            for k, v in saved_settings.items():
                if isinstance(v, dict):
                    _PLUGIN_SETTINGS[k] = dict(v)

        for pid in list(_LOADED_PLUGINS.keys()):
            _unload_plugin(pid)
        _PLUGIN_META.clear()

        plugins = []
        if os.path.isdir(installed_dir):
            for fn in sorted(os.listdir(installed_dir)):
                if fn.endswith(".plugin") or fn.endswith(".py"):
                    full = os.path.join(installed_dir, fn)
                    if os.path.isfile(full):
                        meta = _parse_header_meta(full)
                        plugins.append(_load_plugin(full, meta["id"] in enabled_ids))
        return {"ok": True, "plugins": plugins, "actions": _PENDING_ACTIONS}

    if cmd == "set_enabled":
        pid = req.get("id", "")
        enabled = bool(req.get("enabled", False))
        path = req.get("file_path", "")
        if not path and pid in _PLUGIN_META:
            path = _PLUGIN_META[pid].get("file_path", "")
        if not path or not os.path.isfile(path):
            return {"ok": False, "error": "Plugin file not found"}
        info = _load_plugin(path, enabled)
        return {"ok": True, "plugin": info, "actions": _PENDING_ACTIONS}

    if cmd == "update_setting":
        pid = req.get("id", "")
        key = req.get("key", "")
        val = req.get("value")
        _PLUGIN_SETTINGS.setdefault(pid, {})[key] = val
        inst = _LOADED_PLUGINS.get(pid)
        if inst is not None and hasattr(inst, "on_setting_change"):
            try:
                inst.on_setting_change(key, val)
            except Exception as ex:
                _emit_log(f"on_setting_change error in {pid}: {ex}")
        return {"ok": True, "actions": _PENDING_ACTIONS}

    if cmd == "hook_send":
        text = str(req.get("text", ""))
        peer_id = int(req.get("peer_id", 0) or 0)
        params = _ParamsObj(req)
        strategy = HookStrategy.DEFAULT
        modified = False
        for pid, inst in list(_LOADED_PLUGINS.items()):
            fn = getattr(inst, "on_send_message_hook", None)
            if not callable(fn):
                continue
            try:
                res = fn(0, params)
                if isinstance(res, HookResult):
                    if res.strategy == HookStrategy.CANCEL:
                        strategy = HookStrategy.CANCEL
                        break
                    elif res.strategy in (HookStrategy.MODIFY, HookStrategy.MODIFY_FINAL):
                        if res.params is not None and hasattr(res.params, "message"):
                            params.message = str(res.params.message)
                        modified = True
                        if res.strategy == HookStrategy.MODIFY_FINAL:
                            break
            except Exception as ex:
                _emit_log(f"on_send_message_hook error in {pid}: {ex}")
        return {
            "ok": True,
            "cancel": strategy == HookStrategy.CANCEL,
            "modified": modified or (params.message != text),
            "text": str(params.message),
            "actions": _PENDING_ACTIONS,
        }

    if cmd == "hook_incoming":
        for pid, inst in list(_LOADED_PLUGINS.items()):
            fn = getattr(inst, "on_receive_message_hook", None) or getattr(inst, "on_update_hook", None)
            if not callable(fn):
                continue
            try:
                fn(req)
            except Exception as ex:
                _emit_log(f"on_receive_message_hook error in {pid}: {ex}")
        return {"ok": True, "actions": _PENDING_ACTIONS}

    return {"ok": False, "error": f"Unknown command: {cmd}"}

for raw_line in sys.stdin:
    line = raw_line.strip()
    if not line:
        continue
    req_id = 0
    try:
        req = json.loads(line)
        req_id = req.get("req_id", 0)
        resp = _handle_request(req)
        resp["req_id"] = req_id
    except Exception as ex:
        resp = {"req_id": req_id, "ok": False, "error": f"{type(ex).__name__}: {ex}"}
    sys.stdout.write(json.dumps(resp, ensure_ascii=False) + "\n")
    sys.stdout.flush()
)PGPY";

[[nodiscard]] bool VerifyPythonBinary(const QString &exe) {
	if (exe.trimmed().isEmpty() || !QFileInfo::exists(exe)) {
		return false;
	}
	// Never accept the Microsoft Store redirect stub under WindowsApps
	if (exe.contains(u"WindowsApps"_q, Qt::CaseInsensitive)) {
		return false;
	}
	QProcess probe;
	probe.setProcessChannelMode(QProcess::MergedChannels);
	probe.start(exe, { u"--version"_q });
	if (!probe.waitForStarted(1200) || !probe.waitForFinished(1500)) {
		probe.kill();
		return false;
	}
	if (probe.exitCode() != 0) {
		return false;
	}
	const auto out = QString::fromUtf8(probe.readAll()).trimmed();
	return out.startsWith(u"Python 3"_q, Qt::CaseInsensitive);
}

[[nodiscard]] QString DetectPythonBinary(const QString &customPath) {
	if (!customPath.trimmed().isEmpty() && VerifyPythonBinary(customPath.trimmed())) {
		return customPath.trimmed();
	}
	QStringList candidates;
	for (const auto &c : { u"python3"_q, u"python"_q }) {
		const auto found = QStandardPaths::findExecutable(c);
		if (!found.isEmpty()) {
			candidates.append(found);
		}
	}
#ifdef Q_OS_WIN
	// Ask the Windows Python Launcher (`py -3`) for the real installed interpreter path
	if (const auto pyLauncher = QStandardPaths::findExecutable(u"py"_q); !pyLauncher.isEmpty()) {
		QProcess p;
		p.start(pyLauncher, { u"-3"_q, u"-c"_q, u"import sys; print(sys.executable)"_q });
		if (p.waitForStarted(1200) && p.waitForFinished(1500) && p.exitCode() == 0) {
			const auto resolved = QString::fromUtf8(p.readAllStandardOutput()).trimmed();
			if (!resolved.isEmpty()) {
				candidates.prepend(resolved);
			}
		}
	}
	// Check `where.exe python` so PATH entries after WindowsApps are still discovered
	{
		QProcess w;
		w.start(u"where.exe"_q, { u"python"_q });
		if (w.waitForStarted(1000) && w.waitForFinished(1200) && w.exitCode() == 0) {
			for (const auto &ln : QString::fromUtf8(w.readAllStandardOutput()).split('\n', Qt::SkipEmptyParts)) {
				const auto t = ln.trimmed();
				if (!t.isEmpty() && !t.contains(u"WindowsApps"_q, Qt::CaseInsensitive)) {
					candidates.append(t);
				}
			}
		}
	}
	const auto localApp = qEnvironmentVariable("LOCALAPPDATA");
	if (!localApp.isEmpty()) {
		QDir pyRoot(localApp + u"/Programs/Python"_q);
		if (pyRoot.exists()) {
			for (const auto &d : pyRoot.entryList(QDir::Dirs | QDir::NoDotAndDotDot, QDir::Name | QDir::Reversed)) {
				candidates.append(pyRoot.filePath(d + u"/python.exe"_q));
			}
		}
	}
	for (const auto &base : { u"C:/Program Files"_q, u"C:/"_q }) {
		QDir root(base);
		for (const auto &d : root.entryList({ u"Python3*"_q }, QDir::Dirs, QDir::Name | QDir::Reversed)) {
			candidates.append(root.filePath(d + u"/python.exe"_q));
		}
	}
#endif
	for (const auto &cand : candidates) {
		if (VerifyPythonBinary(cand)) {
			return cand;
		}
	}
	return QString();
}

void ShowPluginToast(const QString &text) {
	if (text.trimmed().isEmpty()) {
		return;
	}
	if (Core::IsAppLaunched()) {
		if (const auto window = Core::App().activeWindow()) {
			window->showToast(text);
		}
	}
}

} // namespace

struct PluginsManager::Impl {
	bool initialized = false;
	bool engineEnabled = true;
	bool allowUnknownSources = false;
	QString customPythonPath;
	QString detectedPythonPath;
	QString pythonVersion;
	QString lastError;
	QStringList customRepos;
	std::set<QString> enabledIds;
	std::set<QString> pinnedIds;
	std::map<QString, QJsonObject> savedSettings;
	std::vector<PluginInfo> plugins;
	QStringList logs;
	std::unique_ptr<QProcess> worker;
	int nextReqId = 1;
	int crashRestarts = 0;
	rpl::event_stream<> changed;

	QString baseDir() const {
		return cWorkingDir() + u"tdata/pixelgram_plugins"_q;
	}

	QString installedDir() const {
		return baseDir() + u"/installed"_q;
	}

	QString catalogCacheDir() const {
		return baseDir() + u"/catalog_cache"_q;
	}

	QString workerPath() const {
		return baseDir() + u"/_host/worker.py"_q;
	}

	QString statePath() const {
		return baseDir() + u"/state.json"_q;
	}

	void appendLog(const QString &line) {
		const auto ts = QDateTime::currentDateTime().toString(u"HH:mm:ss"_q);
		logs.append(u"[%1] %2"_q.arg(ts, line.trimmed()));
		while (logs.size() > kMaxLogLines) {
			logs.removeFirst();
		}
	}

	void ensureDirsAndSeed() {
		QDir().mkpath(installedDir());
		QDir().mkpath(catalogCacheDir());
		QDir().mkpath(baseDir() + u"/_host"_q);

		// Always keep worker.py up to date
		QFile wf(workerPath());
		if (wf.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
			wf.write(kWorkerPyPart1);
			wf.write(kWorkerPyPart2);
			wf.close();
		}

		// No preinstalled plugins — start clean with engine ready for user/catalog installs
		if (!QFileInfo::exists(statePath())) {
			saveState();
		}
	}

	void loadState() {
		QFile f(statePath());
		if (!f.open(QIODevice::ReadOnly)) {
			return;
		}
		const auto doc = QJsonDocument::fromJson(f.readAll());
		if (!doc.isObject()) {
			return;
		}
		const auto obj = doc.object();
		engineEnabled = obj.value(u"engineEnabled"_q).toBool(true);
		allowUnknownSources = obj.value(u"allowUnknownSources"_q).toBool(false);
		customPythonPath = obj.value(u"pythonPath"_q).toString();
		customRepos.clear();
		for (const auto &v : obj.value(u"customRepos"_q).toArray()) {
			const auto s = v.toString().trimmed();
			if (!s.isEmpty() && !customRepos.contains(s)) {
				customRepos.append(s);
			}
		}
		enabledIds.clear();
		for (const auto &v : obj.value(u"enabledIds"_q).toArray()) {
			if (v.isString()) {
				enabledIds.insert(v.toString());
			}
		}
		pinnedIds.clear();
		for (const auto &v : obj.value(u"pinnedIds"_q).toArray()) {
			if (v.isString()) {
				pinnedIds.insert(v.toString());
			}
		}
		savedSettings.clear();
		const auto stObj = obj.value(u"pluginSettings"_q).toObject();
		for (auto it = stObj.begin(); it != stObj.end(); ++it) {
			if (it.value().isObject()) {
				savedSettings[it.key()] = it.value().toObject();
			}
		}
	}

	void saveState() const {
		QDir().mkpath(baseDir());
		QJsonObject obj;
		obj[u"engineEnabled"_q] = engineEnabled;
		obj[u"allowUnknownSources"_q] = allowUnknownSources;
		{
			QJsonArray repos;
			for (const auto &r : customRepos) repos.append(r);
			obj[u"customRepos"_q] = repos;
		}
		obj[u"pythonPath"_q] = customPythonPath;
		QJsonArray enArr;
		for (const auto &id : enabledIds) {
			enArr.append(id);
		}
		obj[u"enabledIds"_q] = enArr;
		QJsonArray pinArr;
		for (const auto &id : pinnedIds) {
			pinArr.append(id);
		}
		obj[u"pinnedIds"_q] = pinArr;
		QJsonObject stObj;
		for (const auto &[id, s] : savedSettings) {
			stObj[id] = s;
		}
		obj[u"pluginSettings"_q] = stObj;
		QFile f(statePath());
		if (f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
			f.write(QJsonDocument(obj).toJson(QJsonDocument::Indented));
			f.close();
		}
	}

	void stopWorker() {
		if (worker) {
			if (worker->state() != QProcess::NotRunning) {
				worker->closeWriteChannel();
				if (!worker->waitForFinished(400)) {
					worker->kill();
					worker->waitForFinished(400);
				}
			}
			worker.reset();
		}
	}

	bool startWorker() {
		stopWorker();
		lastError.clear();
		pythonVersion.clear();
		if (!engineEnabled) {
			return false;
		}
		detectedPythonPath = DetectPythonBinary(customPythonPath);
		if (detectedPythonPath.isEmpty()) {
			lastError = Tr(
				u"Python 3 не найден. Установите Python 3 или укажите путь к python.exe в настройках движка."_q,
				u"Python 3 not found. Install Python 3 or set a custom Python path in Engine Settings."_q);
			appendLog(lastError);
			return false;
		}
		worker = std::make_unique<QProcess>();
		auto env = QProcessEnvironment::systemEnvironment();
		env.insert(u"PYTHONUTF8"_q, u"1"_q);
		env.insert(u"PYTHONUNBUFFERED"_q, u"1"_q);
		env.insert(u"PG_LOCALE"_q, IsRussian() ? u"ru"_q : u"en"_q);
		worker->setProcessEnvironment(env);
		worker->setWorkingDirectory(baseDir());
		worker->start(detectedPythonPath, { u"-u"_q, workerPath() });
		if (!worker->waitForStarted(2500)) {
			lastError = Tr(
				u"Не удалось запустить Python-воркер: "_q,
				u"Failed to start Python worker: "_q) + worker->errorString();
			appendLog(lastError);
			worker.reset();
			return false;
		}
		const auto ping = callWorker({ { u"cmd"_q, u"ping"_q } }, 2000);
		if (!ping.value(u"ok"_q).toBool()) {
			lastError = ping.value(u"error"_q).toString(u"Worker ping failed"_q);
			appendLog(lastError);
			stopWorker();
			return false;
		}
		pythonVersion = ping.value(u"python"_q).toString();
		crashRestarts = 0;
		appendLog(u"Worker started (Python %1 at %2)"_q.arg(pythonVersion, detectedPythonPath));
		return true;
	}

	void drainStderr() {
		if (!worker) {
			return;
		}
		const auto errBytes = worker->readAllStandardError();
		if (!errBytes.isEmpty()) {
			for (const auto &line : QString::fromUtf8(errBytes).split('\n', Qt::SkipEmptyParts)) {
				appendLog(line);
			}
		}
	}

	QJsonObject callWorker(QJsonObject req, int timeoutMs = kWorkerCallTimeoutMs) {
		if (!worker || worker->state() != QProcess::Running) {
			return { { u"ok"_q, false }, { u"error"_q, u"Worker not running"_q } };
		}
		const auto rid = nextReqId++;
		req[u"req_id"_q] = rid;
		const auto payload = QJsonDocument(req).toJson(QJsonDocument::Compact) + '\n';
		worker->write(payload);
		worker->waitForBytesWritten(300);

		const auto deadline = QDateTime::currentMSecsSinceEpoch() + timeoutMs;
		QByteArray buffer;
		while (QDateTime::currentMSecsSinceEpoch() < deadline) {
			drainStderr();
			if (worker->canReadLine()) {
				const auto line = worker->readLine().trimmed();
				if (line.isEmpty()) {
					continue;
				}
				const auto doc = QJsonDocument::fromJson(line);
				if (doc.isObject()) {
					const auto obj = doc.object();
					if (obj.value(u"req_id"_q).toInt() == rid) {
						return obj;
					}
				}
				continue;
			}
			const auto left = int(std::max<qint64>(10, deadline - QDateTime::currentMSecsSinceEpoch()));
			if (!worker->waitForReadyRead(std::min(left, 100))) {
				if (worker->state() != QProcess::Running) {
					drainStderr();
					return { { u"ok"_q, false }, { u"error"_q, u"Worker exited unexpectedly"_q } };
				}
			}
		}
		drainStderr();
		return { { u"ok"_q, false }, { u"error"_q, u"Worker call timed out"_q } };
	}

	PluginInfo parsePluginJson(const QJsonObject &o) const {
		PluginInfo info;
		info.id = o.value(u"id"_q).toString();
		info.name = o.value(u"name"_q).toString(info.id);
		info.version = o.value(u"version"_q).toString(u"1.0.0"_q);
		info.author = o.value(u"author"_q).toString(u"Community"_q);
		info.description = o.value(u"description"_q).toString();
		info.filePath = o.value(u"file_path"_q).toString();
		info.iconSpec = o.value(u"icon_spec"_q).toString();
		info.iconColor = o.value(u"icon_color"_q).toString(u"#5B6CE2"_q);
		for (const auto &cv : o.value(u"categories"_q).toArray()) {
			if (cv.isString()) info.categories.append(cv.toString());
		}
		info.compatibility = o.value(u"compatibility"_q).toString(u"desktop"_q);
		info.error = o.value(u"error"_q).toString();
		info.enabled = o.value(u"enabled"_q).toBool();
		info.loaded = o.value(u"loaded"_q).toBool();
		info.pinned = pinnedIds.contains(info.id);
		for (const auto &sv : o.value(u"settings"_q).toArray()) {
			const auto so = sv.toObject();
			PluginSettingItem item;
			item.type = so.value(u"type"_q).toString();
			item.key = so.value(u"key"_q).toString();
			item.text = so.value(u"text"_q).toString();
			item.subtext = so.value(u"subtext"_q).toString();
			item.defaultValue = so.value(u"default"_q).toVariant();
			item.value = so.value(u"value"_q).toVariant();
			for (const auto &iv : so.value(u"items"_q).toArray()) {
				item.items.push_back(iv.toString());
			}
			info.settings.push_back(std::move(item));
		}
		return info;
	}

	void scanOfflineFallback() {
		plugins.clear();
		QDir dir(installedDir());
		const auto files = dir.entryList({ u"*.plugin"_q, u"*.py"_q }, QDir::Files, QDir::Name);
		for (const auto &fn : files) {
			const auto full = dir.filePath(fn);
			PluginInfo info;
			info.filePath = full;
			info.id = QFileInfo(full).completeBaseName();
			info.name = info.id;
			info.version = u"1.0.0"_q;
			info.author = u"Community"_q;
			info.iconColor = u"#5B6CE2"_q;
			info.compatibility = u"desktop"_q;
			QFile f(full);
			if (f.open(QIODevice::ReadOnly)) {
				const auto src = QString::fromUtf8(f.read(32768));
				const auto extract = [&](const QString &field) -> QString {
					const auto lines = src.split('\n');
					for (const auto &ln : lines) {
						const auto t = ln.trimmed();
						if (t.startsWith(field)) {
							const auto eq = t.indexOf('=');
							if (eq > 0) {
								auto val = t.mid(eq + 1).trimmed();
								if ((val.startsWith('"') && val.endsWith('"'))
									|| (val.startsWith('\'') && val.endsWith('\''))) {
									val = val.mid(1, val.size() - 2);
								}
								return val;
							}
						}
					}
					return QString();
				};
				if (const auto v = extract(u"__id__"_q); !v.isEmpty()) info.id = v;
				if (const auto v = extract(u"__name__"_q); !v.isEmpty()) info.name = v;
				if (const auto v = extract(u"__version__"_q); !v.isEmpty()) info.version = v;
				if (const auto v = extract(u"__author__"_q); !v.isEmpty()) info.author = v;
				if (const auto v = extract(u"__description__"_q); !v.isEmpty()) info.description = v;
				if (const auto v = extract(u"__icon_color__"_q); !v.isEmpty()) info.iconColor = v;
			}
			info.enabled = enabledIds.contains(info.id);
			info.pinned = pinnedIds.contains(info.id);
			info.loaded = false;
			plugins.push_back(std::move(info));
		}
	}

	void scanAll() {
		if (!engineEnabled || !worker || worker->state() != QProcess::Running) {
			scanOfflineFallback();
			changed.fire({});
			return;
		}
		QJsonArray enArr;
		for (const auto &id : enabledIds) {
			enArr.append(id);
		}
		QJsonObject stObj;
		for (const auto &[id, s] : savedSettings) {
			stObj[id] = s;
		}
		const auto resp = callWorker({
			{ u"cmd"_q, u"scan"_q },
			{ u"installed_dir"_q, installedDir() },
			{ u"enabled_ids"_q, enArr },
			{ u"settings"_q, stObj },
		}, 3500);
		if (!resp.value(u"ok"_q).toBool()) {
			lastError = resp.value(u"error"_q).toString();
			scanOfflineFallback();
		} else {
			plugins.clear();
			for (const auto &pv : resp.value(u"plugins"_q).toArray()) {
				plugins.push_back(parsePluginJson(pv.toObject()));
			}
		}
		changed.fire({});
	}
};

PluginsManager::PluginsManager()
: _impl(std::make_unique<Impl>()) {
}

PluginsManager::~PluginsManager() {
	if (_impl) {
		_impl->stopWorker();
	}
}

void PluginsManager::ensureInitialized() {
	if (_impl->initialized) {
		return;
	}
	_impl->initialized = true;
	_impl->ensureDirsAndSeed();
	_impl->loadState();
	if (_impl->engineEnabled) {
		_impl->startWorker();
	}
	_impl->scanAll();
}

void PluginsManager::stopIfIdle() {
	if (!_impl || !_impl->initialized) {
		return;
	}
	if (_impl->enabledIds.empty() && _impl->worker) {
		_impl->stopWorker();
	}
}

bool PluginsManager::engineEnabled() const {
	return _impl->engineEnabled;
}

void PluginsManager::setEngineEnabled(bool enabled) {
	ensureInitialized();
	if (_impl->engineEnabled == enabled) {
		return;
	}
	_impl->engineEnabled = enabled;
	_impl->saveState();
	if (enabled) {
		_impl->startWorker();
	} else {
		_impl->stopWorker();
	}
	_impl->scanAll();
}

bool PluginsManager::allowUnknownSources() const {
	return _impl->allowUnknownSources;
}

void PluginsManager::setAllowUnknownSources(bool allow) {
	ensureInitialized();
	if (_impl->allowUnknownSources == allow) {
		return;
	}
	_impl->allowUnknownSources = allow;
	_impl->saveState();
	_impl->changed.fire({});
}

QStringList PluginsManager::customCatalogRepos() const {
	return _impl->customRepos;
}

bool PluginsManager::addCatalogRepo(const QString &url) {
	ensureInitialized();
	const auto cleaned = url.trimmed();
	if (cleaned.isEmpty() || _impl->customRepos.contains(cleaned)) {
		return false;
	}
	_impl->customRepos.append(cleaned);
	_impl->saveState();
	_impl->changed.fire({});
	return true;
}

bool PluginsManager::removeCatalogRepo(const QString &url) {
	ensureInitialized();
	if (_impl->customRepos.removeAll(url.trimmed()) > 0) {
		_impl->saveState();
		_impl->changed.fire({});
		return true;
	}
	return false;
}

bool PluginsManager::isRunning() const {
	return _impl->engineEnabled
		&& _impl->worker
		&& _impl->worker->state() == QProcess::Running;
}

QString PluginsManager::pythonExecutable() const {
	return _impl->detectedPythonPath;
}

QString PluginsManager::customPythonPath() const {
	return _impl->customPythonPath;
}

void PluginsManager::setCustomPythonPath(const QString &path) {
	ensureInitialized();
	_impl->customPythonPath = path.trimmed();
	_impl->saveState();
	if (_impl->engineEnabled) {
		_impl->startWorker();
		_impl->scanAll();
	} else {
		_impl->changed.fire({});
	}
}

QString PluginsManager::pythonVersion() const {
	return _impl->pythonVersion;
}

QString PluginsManager::lastEngineError() const {
	return _impl->lastError;
}

QString PluginsManager::pluginsDir() const {
	return _impl->baseDir();
}

QString PluginsManager::installedDir() const {
	return _impl->installedDir();
}

QString PluginsManager::catalogCacheDir() const {
	QDir().mkpath(_impl->catalogCacheDir());
	return _impl->catalogCacheDir();
}

PluginSecurityReport PluginsManager::analyzePluginFile(
		const QString &filePath,
		bool trustedSource) const {
	PluginSecurityReport rep;
	rep.filePath = filePath;
	rep.trusted = trustedSource;
	const auto baseName = QFileInfo(filePath).completeBaseName();
	rep.id = baseName;
	rep.name = baseName;
	rep.name.replace('_', ' ');
	rep.version = u"1.0.0"_q;
	rep.author = u"Community"_q;
	rep.riskLevel = u"safe"_q;
	rep.compatibility = u"desktop"_q;

	QFile f(filePath);
	if (!f.open(QIODevice::ReadOnly)) {
		rep.riskLevel = u"warning"_q;
		rep.findings.push_back({
			.severity = u"warning"_q,
			.category = u"files"_q,
			.title = Tr(u"Не удалось прочитать файл"_q, u"Could not read file"_q),
			.detail = filePath,
		});
		return rep;
	}
	const auto src = QString::fromUtf8(f.read(512 * 1024));
	const auto srcLower = src.toLower();

	// 1. Metadata extraction (supports single, double, and triple quotes)
	const auto extractField = [&](const QString &field) -> QString {
		const QRegularExpression reTriple(
			u"(?:^|\\n)\\s*"_q + field + u"\\s*=\\s*(?:r|u|f)?(?:\"\"\"([\\s\\S]*?)\"\"\"|'''([\\s\\S]*?)''')"_q);
		const auto mt = reTriple.match(src);
		if (mt.hasMatch()) {
			const auto v = mt.captured(1).isEmpty() ? mt.captured(2) : mt.captured(1);
			if (!v.trimmed().isEmpty()) {
				return v.trimmed();
			}
		}
		const QRegularExpression reSingle(
			u"(?:^|\\n)\\s*"_q + field + u"\\s*=\\s*(?:r|u|f)?(?:\"([^\"\\r\\n]*)\"|'([^'\\r\\n]*)')"_q);
		const auto ms = reSingle.match(src);
		if (ms.hasMatch()) {
			const auto v = ms.captured(1).isEmpty() ? ms.captured(2) : ms.captured(1);
			if (!v.trimmed().isEmpty()) {
				return v.trimmed();
			}
		}
		return QString();
	};

	if (const auto v = extractField(u"__id__"_q); !v.isEmpty()) rep.id = v;
	if (const auto v = extractField(u"__name__"_q); !v.isEmpty()) rep.name = v;
	if (const auto v = extractField(u"__version__"_q); !v.isEmpty()) rep.version = v;
	if (const auto v = extractField(u"__author__"_q); !v.isEmpty()) rep.author = v;
	if (const auto v = extractField(u"__description__"_q); !v.isEmpty()) rep.description = v;
	if (const auto v = extractField(u"__icon__"_q); !v.isEmpty()) rep.iconSpec = v;
	if (const auto v = extractField(u"__icon_color__"_q); !v.isEmpty()) rep.iconColor = v;

	// Parse categories (supports string "media,tools" or list ["media", "tools"])
	const auto rawCat = extractField(u"__category__"_q).isEmpty()
		? extractField(u"__categories__"_q)
		: extractField(u"__category__"_q);
	const auto knownCats = QStringList{
		u"appearance"_q, u"chats"_q, u"media"_q, u"privacy"_q,
		u"tools"_q, u"integrations"_q, u"fun"_q, u"libraries"_q,
	};
	auto addCat = [&](const QString &c) {
		const auto lc = c.trimmed().toLower();
		if (knownCats.contains(lc) && !rep.categories.contains(lc) && rep.categories.size() < 3) {
			rep.categories.append(lc);
		}
	};
	if (!rawCat.isEmpty()) {
		for (const auto &part : rawCat.split(',')) addCat(part);
	} else {
		const QRegularExpression reCatList(u"(?:^|\\n)\\s*__categor(?:y|ies)__\\s*=\\s*\\[([^\\]]+)\\]"_q);
		const auto ml = reCatList.match(src);
		if (ml.hasMatch()) {
			for (auto part : ml.captured(1).split(',')) {
				part = part.trimmed();
				part.remove('"');
				part.remove('\'');
				addCat(part);
			}
		}
	}
	// Infer categories cleanly when plugin doesn't declare __category__
	if (rep.categories.isEmpty()) {
		const auto hay = (rep.name + u" "_q + rep.description + u" "_q + baseName).toLower();
		if (hay.contains(u"yt-dlp"_q) || hay.contains(u"video"_q) || hay.contains(u"music"_q)
			|| hay.contains(u"audio"_q) || hay.contains(u"photo"_q) || hay.contains(u"round"_q)
			|| hay.contains(u"видео"_q) || hay.contains(u"музык"_q) || hay.contains(u"медиа"_q) || hay.contains(u"круж"_q)) {
			addCat(u"media"_q);
		}
		if (hay.contains(u"scam"_q) || hay.contains(u"ghost"_q) || hay.contains(u"privacy"_q)
			|| hay.contains(u"hide"_q) || hay.contains(u"скам"_q) || hay.contains(u"мошен"_q) || hay.contains(u"приват"_q)) {
			addCat(u"privacy"_q);
		}
		if (hay.contains(u"theme"_q) || hay.contains(u"palette"_q) || hay.contains(u"color"_q)
			|| hay.contains(u"icon"_q) || hay.contains(u"тем"_q) || hay.contains(u"палитр"_q) || hay.contains(u"иконк"_q)) {
			addCat(u"appearance"_q);
		}
		if (hay.contains(u"gemini"_q) || hay.contains(u"openai"_q) || hay.contains(u"gpt"_q)
			|| hay.contains(u"translate"_q) || hay.contains(u"api"_q) || hay.contains(u"github"_q)
			|| hay.contains(u"spotify"_q) || hay.contains(u"ии"_q) || hay.contains(u"перевод"_q)) {
			addCat(u"integrations"_q);
		}
		if (hay.contains(u"message"_q) || hay.contains(u"chat"_q) || hay.contains(u"clean"_q)
			|| hay.contains(u"forward"_q) || hay.contains(u"channel"_q) || hay.contains(u"сообщен"_q)
			|| hay.contains(u"чат"_q) || hay.contains(u"канал"_q) || hay.contains(u"очистк"_q)) {
			addCat(u"chats"_q);
		}
		if (hay.contains(u"fun"_q) || hay.contains(u"game"_q) || hay.contains(u"meme"_q) || hay.contains(u"pet"_q)) {
			addCat(u"fun"_q);
		}
		if (rep.categories.isEmpty()) {
			addCat(u"tools"_q);
		}
	}

	// 2. Security Analyzer (ported from Android AnalysisCatalog)
	auto addCap = [&](const QString &cap) {
		if (!rep.capabilities.contains(cap)) {
			rep.capabilities.append(cap);
		}
	};
	auto bumpRisk = [&](const QString &lvl) {
		const auto rank = [](const QString &r) {
			if (r == u"malicious"_q) return 3;
			if (r == u"dangerous"_q) return 2;
			if (r == u"warning"_q) return 1;
			return 0;
		};
		if (rank(lvl) > rank(rep.riskLevel)) {
			rep.riskLevel = lvl;
		}
	};
	auto addFinding = [&](const QString &sev, const QString &cat, const QString &title, const QString &detail) {
		bumpRisk(sev);
		addCap(cat);
		rep.findings.push_back({ sev, cat, title, detail });
	};

	const auto hasAny = [&](std::initializer_list<const char16_t*> needles) {
		for (const auto *n : needles) {
			if (srcLower.contains(QStringView(n))) {
				return true;
			}
		}
		return false;
	};
	const auto collectMatched = [&](std::initializer_list<std::pair<const char16_t*, const char16_t*>> items) {
		QStringList matched;
		for (const auto &[needle, display] : items) {
			if (srcLower.contains(QStringView(needle))) {
				const auto s = QStringView(display).toString();
				if (!matched.contains(s)) matched.append(s);
			}
		}
		return matched;
	};

	// Critical / Malicious patterns (30s countdown!)
	{
		const auto webhooks = collectMatched({
			{ u"discord.com/api/webhooks", u"discord.com/api/webhooks" },
			{ u"discordapp.com/api/webhooks", u"discordapp.com/api/webhooks" },
		});
		const auto sens = collectMatched({
			{ u"tdata", u"tdata" },
			{ u"auth_key", u"auth_key" },
			{ u"password", u"password" },
			{ u"cookie", u"cookie" },
			{ u"wallet", u"wallet" },
			{ u"seed phrase", u"seed phrase" },
		});
		if (!webhooks.isEmpty() && !sens.isEmpty()) {
			addFinding(u"malicious"_q, u"account"_q,
				Tr(u"Возможная кража данных через webhook"_q, u"Possible data exfiltration via webhook"_q),
				Tr(u"Найдено: %1 + %2"_q, u"Detected: %1 + %2"_q).arg(webhooks.join(u", "_q), sens.join(u", "_q)));
		}
	}
	{
		const auto takeover = collectMatched({
			{ u"tl_account_updatepasswordsettings", u"TL_account_updatePasswordSettings" },
			{ u"tl_auth_exportlogintoken", u"TL_auth_exportLoginToken" },
			{ u"tl_account_resetauthorizations", u"TL_account_resetAuthorizations" },
			{ u"exportauthorization", u"ExportAuthorization" },
		});
		if (!takeover.isEmpty()) {
			addFinding(u"malicious"_q, u"account"_q,
				Tr(u"Операции захвата аккаунта Telegram"_q, u"Telegram account takeover API calls"_q),
				Tr(u"Вызовы в коде: %1"_q, u"Calls found: %1"_q).arg(takeover.join(u", "_q)));
		}
	}
	{
		const auto decoders = collectMatched({
			{ u"base64.b64decode", u"base64.b64decode" },
			{ u"zlib.decompress", u"zlib.decompress" },
			{ u"marshal.loads", u"marshal.loads" },
			{ u"codecs.decode", u"codecs.decode" },
		});
		const auto runners = collectMatched({
			{ u"exec(", u"exec()" },
			{ u"eval(", u"eval()" },
			{ u"compile(", u"compile()" },
		});
		const auto shellDl = collectMatched({
			{ u"powershell -enc", u"powershell -enc" },
			{ u"powershell -e ", u"powershell -e" },
			{ u"| sh", u"| sh" },
			{ u"| bash", u"| bash" },
		});
		if (!decoders.isEmpty() && !runners.isEmpty()) {
			addFinding(u"malicious"_q, u"code"_q,
				Tr(u"Обфусцированное выполнение кода"_q, u"Obfuscated code execution"_q),
				Tr(u"Найдена связка: %1 → %2"_q, u"Matched chain: %1 → %2"_q).arg(decoders.join(u", "_q), runners.join(u", "_q)));
		} else if (!shellDl.isEmpty()) {
			addFinding(u"malicious"_q, u"code"_q,
				Tr(u"Удалённый запуск shell-скрипта"_q, u"Remote shell script execution"_q),
				Tr(u"Обнаружено в коде: %1"_q, u"Detected in code: %1"_q).arg(shellDl.join(u", "_q)));
		}
	}
	{
		const auto secrets = collectMatched({
			{ u"tdata", u"tdata" },
			{ u"key_datas", u"key_datas" },
			{ u"seed phrase", u"seed phrase" },
			{ u"mnemonic", u"mnemonic" },
			{ u"metamask", u"MetaMask" },
			{ u"tonkeeper", u"Tonkeeper" },
		});
		if (!secrets.isEmpty()) {
			addFinding(u"malicious"_q, u"account"_q,
				Tr(u"Доступ к сессиям Telegram / кошелькам"_q, u"Access to Telegram sessions / wallets"_q),
				Tr(u"Упоминания в коде: %1"_q, u"Referenced in code: %1"_q).arg(secrets.join(u", "_q)));
		}
	}

	// Dangerous patterns (exact matched calls, 30s review timer!)
	{
		const auto procCalls = collectMatched({
			{ u"subprocess.popen", u"subprocess.Popen" },
			{ u"subprocess.run", u"subprocess.run" },
			{ u"subprocess.call", u"subprocess.call" },
			{ u"os.system(", u"os.system()" },
			{ u"os.popen(", u"os.popen()" },
			{ u"ctypes.windll", u"ctypes.windll" },
			{ u"ctypes.cdll", u"ctypes.CDLL" },
		});
		if (!procCalls.isEmpty()) {
			addFinding(u"dangerous"_q, u"device"_q,
				Tr(u"Запуск системных процессов / нативных библиотек"_q, u"Executes OS processes / native libraries"_q),
				Tr(u"Вызовы в коде: %1"_q, u"Detected calls: %1"_q).arg(procCalls.join(u", "_q)));
		}
	}
	{
		const auto dynCalls = collectMatched({
			{ u"exec(", u"exec()" },
			{ u"eval(", u"eval()" },
			{ u"__import__(", u"__import__()" },
			{ u"importlib.import_module", u"importlib.import_module" },
		});
		if (!dynCalls.isEmpty()) {
			addFinding(u"warning"_q, u"code"_q,
				Tr(u"Динамическое выполнение Python-кода"_q, u"Dynamic Python code execution"_q),
				Tr(u"Вызовы в коде: %1"_q, u"Detected calls: %1"_q).arg(dynCalls.join(u", "_q)));
		}
	}
	{
		const auto delCalls = collectMatched({
			{ u"shutil.rmtree", u"shutil.rmtree()" },
			{ u"os.remove(", u"os.remove()" },
			{ u"os.unlink(", u"os.unlink()" },
		});
		if (!delCalls.isEmpty()) {
			addFinding(u"warning"_q, u"files"_q,
				Tr(u"Удаление локальных файлов"_q, u"Deletes local files"_q),
				Tr(u"Вызовы в коде: %1"_q, u"Detected calls: %1"_q).arg(delCalls.join(u", "_q)));
		}
	}

	// Network requests with exact extracted hostnames
	{
		const auto netLibs = collectMatched({
			{ u"requests.", u"requests" },
			{ u"urllib", u"urllib" },
			{ u"http.client", u"http.client" },
			{ u"httpx", u"httpx" },
			{ u"aiohttp", u"aiohttp" },
			{ u"websocket", u"websocket" },
			{ u"socket.socket", u"socket" },
		});
		if (!netLibs.isEmpty()) {
			QStringList hosts;
			const QRegularExpression reHost(u"https?://([a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})"_q);
			auto it = reHost.globalMatch(src);
			while (it.hasNext() && hosts.size() < 4) {
				const auto h = it.next().captured(1).toLower();
				if (!hosts.contains(h)) hosts.append(h);
			}
			const auto detail = hosts.isEmpty()
				? Tr(u"Библиотеки: %1"_q, u"Libraries: %1"_q).arg(netLibs.join(u", "_q))
				: Tr(u"Домены: %1 (%2)"_q, u"Hosts: %1 (%2)"_q).arg(hosts.join(u", "_q), netLibs.join(u", "_q));
			addFinding(u"warning"_q, u"network"_q,
				Tr(u"Сетевые запросы в интернет"_q, u"External network requests"_q),
				detail);
		}
	}
	if (hasAny({ u"open(", u"pathlib", u"write_text", u"write_bytes", u"shutil." })) {
		addCap(u"files"_q);
	}
	if (hasAny({ u"send_message", u"edit_message", u"delete_messages", u"get_user_config", u"get_account_instance", u"send_request" })) {
		addCap(u"account"_q);
	}
	if (hasAny({ u"platform.", u"os.environ", u"clipboard", u"winreg", u"android.os" })) {
		addCap(u"device"_q);
	}
	if (hasAny({ u"baseplugin", u"hook_method", u"on_send_message_hook", u"on_update_hook", u"add_menu_item" })) {
		addCap(u"app"_q);
	}
	if (hasAny({ u"compile(", u"ast.", u"inspect.", u"sys.modules" })) {
		addCap(u"code"_q);
	}

	if (rep.riskLevel == u"malicious"_q || rep.riskLevel == u"dangerous"_q) {
		rep.cooldownSeconds = 30;
	}

	// 3. Strict, Honest Android -> Desktop Compatibility Classification
	const auto hasDex = hasAny({
		u"inmemorydexclassloader", u"__dex_begin__", u"dexclassloader", u"dalvik.system",
	});
	const auto hasRealDesktopHooks = hasAny({
		u"def on_send_message_hook", u"add_on_send_message_hook",
		u"def on_receive_message_hook", u"def on_update_hook", u"add_on_update_hook",
		u"def on_outgoing", u"def on_incoming",
	});
	const auto hasHardAndroidJava = hasAny({
		u"jclass(", u"dynamic_proxy", u"xposedhelpers", u"de.robv.android.xposed",
		u"hook_method(", u"hook_all_methods(",
		u"find_class(\"org.telegram.ui", u"find_class('org.telegram.ui",
		u"android.view.", u"android.widget.", u"java.lang.reflect",
	});
	const auto hasSoftAndroidImports = hasAny({
		u"org.telegram.", u"android_utils", u"hook_utils", u"java.", u"android.",
	});

	if (hasDex) {
		rep.compatibility = u"android_only"_q;
		rep.compatReason = Tr(
			u"Содержит скомпилированный Android DEX-байткод (InMemoryDexClassLoader) — запуск на C++/Qt ПК невозможен."_q,
			u"Contains compiled Android DEX bytecode (InMemoryDexClassLoader) — cannot run on C++/Qt Desktop."_q);
	} else if (hasRealDesktopHooks && !hasHardAndroidJava) {
		rep.compatibility = u"desktop"_q;
		rep.compatReason = Tr(
			u"Полностью совместим с PixelGram Desktop (хуки сообщений/команд на Python)."_q,
			u"Fully compatible with PixelGram Desktop (Python message/command hooks)."_q);
	} else if (hasRealDesktopHooks && hasHardAndroidJava) {
		rep.compatibility = u"partial"_q;
		rep.compatReason = Tr(
			u"Частичная совместимость: команды и обработка сообщений работают на ПК, Android UI-хуки отключены."_q,
			u"Partially compatible: command and message hooks run on Desktop; Android UI hooks are skipped."_q);
	} else if (hasHardAndroidJava) {
		rep.compatibility = u"android_only"_q;
		rep.compatReason = Tr(
			u"Использует Android Java / Xposed UI-хуки без обработчиков сообщений — не работает на ПК."_q,
			u"Uses Android Java / Xposed UI hooks without message hooks — Android only."_q);
	} else if (!hasSoftAndroidImports) {
		rep.compatibility = u"desktop"_q;
		rep.compatReason = Tr(
			u"Чистый Python-плагин — полностью совместим с PixelGram Desktop."_q,
			u"Pure Python plugin — fully compatible with PixelGram Desktop."_q);
	} else {
		rep.compatibility = u"android_only"_q;
		rep.compatReason = Tr(
			u"Завязан на Android API без кроссплатформенных хуков сообщений — не работает на ПК."_q,
			u"Relies on Android APIs without cross-platform message hooks — Android only."_q);
	}

	return rep;
}

void PluginsManager::restartEngine() {
	ensureInitialized();
	_impl->ensureDirsAndSeed();
	if (_impl->engineEnabled) {
		_impl->startWorker();
	} else {
		_impl->stopWorker();
	}
	_impl->scanAll();
}

void PluginsManager::reloadPlugins() {
	ensureInitialized();
	_impl->scanAll();
}

const std::vector<PluginInfo> &PluginsManager::plugins() const {
	return _impl->plugins;
}

const PluginInfo *PluginsManager::findPlugin(const QString &id) const {
	for (const auto &p : _impl->plugins) {
		if (p.id == id) {
			return &p;
		}
	}
	return nullptr;
}

bool PluginsManager::isFileNameInstalled(const QString &fileName) const {
	for (const auto &p : _impl->plugins) {
		if (QFileInfo(p.filePath).fileName().compare(fileName, Qt::CaseInsensitive) == 0) {
			return true;
		}
	}
	return false;
}

bool PluginsManager::registerDownloadedPlugin(const QString &installedFilePath) {
	ensureInitialized();
	if (!QFileInfo::exists(installedFilePath)) {
		return false;
	}
	const auto fn = QFileInfo(installedFilePath).fileName();
	_impl->appendLog(u"Downloaded plugin from catalog: "_q + fn);
	_impl->scanAll();
	for (const auto &p : _impl->plugins) {
		if (QFileInfo(p.filePath).fileName().compare(fn, Qt::CaseInsensitive) == 0) {
			setPluginEnabled(p.id, true);
			return true;
		}
	}
	return true;
}

bool PluginsManager::setPluginEnabled(const QString &id, bool enabled) {
	ensureInitialized();
	if (enabled) {
		_impl->enabledIds.insert(id);
	} else {
		_impl->enabledIds.erase(id);
	}
	_impl->saveState();
	if (isRunning()) {
		QString path;
		if (const auto p = findPlugin(id)) {
			path = p->filePath;
		}
		const auto resp = _impl->callWorker({
			{ u"cmd"_q, u"set_enabled"_q },
			{ u"id"_q, id },
			{ u"enabled"_q, enabled },
			{ u"file_path"_q, path },
		}, 2500);
		if (resp.value(u"ok"_q).toBool()) {
			const auto updated = _impl->parsePluginJson(resp.value(u"plugin"_q).toObject());
			for (auto &p : _impl->plugins) {
				if (p.id == id) {
					p = updated;
					break;
				}
			}
			_impl->changed.fire({});
			return true;
		}
	}
	_impl->scanAll();
	return true;
}

bool PluginsManager::setPluginPinned(const QString &id, bool pinned) {
	ensureInitialized();
	if (pinned) {
		_impl->pinnedIds.insert(id);
	} else {
		_impl->pinnedIds.erase(id);
	}
	_impl->saveState();
	for (auto &p : _impl->plugins) {
		if (p.id == id) {
			p.pinned = pinned;
			break;
		}
	}
	_impl->changed.fire({});
	return true;
}

bool PluginsManager::updatePluginSetting(
		const QString &id,
		const QString &key,
		const QVariant &value) {
	ensureInitialized();
	auto &st = _impl->savedSettings[id];
	st[key] = QJsonValue::fromVariant(value);
	_impl->saveState();
	for (auto &p : _impl->plugins) {
		if (p.id == id) {
			for (auto &item : p.settings) {
				if (item.key == key) {
					item.value = value;
				}
			}
			break;
		}
	}
	if (isRunning()) {
		_impl->callWorker({
			{ u"cmd"_q, u"update_setting"_q },
			{ u"id"_q, id },
			{ u"key"_q, key },
			{ u"value"_q, QJsonValue::fromVariant(value) },
		}, 1000);
	}
	_impl->changed.fire({});
	return true;
}

bool PluginsManager::installPluginFromFile(
		const QString &sourcePath,
		QString *outError) {
	ensureInitialized();
	QFileInfo srcInfo(sourcePath);
	if (!srcInfo.exists() || !srcInfo.isFile()) {
		if (outError) {
			*outError = Tr(u"Файл плагина не найден"_q, u"Plugin file not found"_q);
		}
		return false;
	}
	const auto ext = srcInfo.suffix().toLower();
	if (ext != u"plugin"_q && ext != u"py"_q) {
		if (outError) {
			*outError = Tr(
				u"Поддерживаются файлы .plugin и .py"_q,
				u"Only .plugin and .py files are supported"_q);
		}
		return false;
	}
	const auto dstPath = _impl->installedDir() + u"/"_q + srcInfo.fileName();
	if (QFileInfo::exists(dstPath)) {
		QFile::remove(dstPath);
	}
	if (!QFile::copy(sourcePath, dstPath)) {
		if (outError) {
			*outError = Tr(u"Не удалось скопировать файл плагина"_q, u"Failed to copy plugin file"_q);
		}
		return false;
	}
	_impl->appendLog(u"Installed plugin file: "_q + srcInfo.fileName());
	_impl->scanAll();
	// Auto-enable newly installed plugin
	for (const auto &p : _impl->plugins) {
		if (QFileInfo(p.filePath).fileName() == srcInfo.fileName()) {
			setPluginEnabled(p.id, true);
			break;
		}
	}
	return true;
}

bool PluginsManager::uninstallPlugin(const QString &id) {
	ensureInitialized();
	QString path;
	if (const auto p = findPlugin(id)) {
		path = p->filePath;
	}
	_impl->enabledIds.erase(id);
	_impl->pinnedIds.erase(id);
	_impl->savedSettings.erase(id);
	_impl->saveState();
	if (!path.isEmpty() && QFileInfo::exists(path)) {
		QFile::remove(path);
	}
	_impl->appendLog(u"Uninstalled plugin: "_q + id);
	_impl->scanAll();
	return true;
}

QStringList PluginsManager::recentLogs() const {
	return _impl->logs;
}

PluginSendOutcome PluginsManager::processOutgoingMessage(
		Main::Session *session,
		PeerData *peer,
		const QString &text,
		int64 replyToMsgId) {
	PluginSendOutcome out;
	if (!isRunning() || _impl->enabledIds.empty() || text.isEmpty()) {
		return out;
	}
	const auto resp = _impl->callWorker({
		{ u"cmd"_q, u"hook_send"_q },
		{ u"peer_id"_q, qint64(peer ? peer->id.value : 0) },
		{ u"peer_title"_q, peer ? peer->name() : QString() },
		{ u"text"_q, text },
		{ u"reply_to_msg_id"_q, qint64(replyToMsgId) },
	}, kSendHookTimeoutMs);
	if (!resp.value(u"ok"_q).toBool()) {
		return out;
	}
	out.cancel = resp.value(u"cancel"_q).toBool();
	out.modified = resp.value(u"modified"_q).toBool();
	out.newText = resp.value(u"text"_q).toString();
	for (const auto &av : resp.value(u"actions"_q).toArray()) {
		const auto ao = av.toObject();
		const auto type = ao.value(u"type"_q).toString();
		if (type == u"toast"_q) {
			const auto msg = ao.value(u"text"_q).toString();
			out.toasts.append(msg);
			ShowPluginToast(msg);
		} else if (type == u"send"_q) {
			out.extraSends.push_back({
				int64(ao.value(u"peer_id"_q).toVariant().toLongLong()),
				ao.value(u"text"_q).toString(),
			});
		}
	}
	return out;
}

void PluginsManager::processIncomingMessage(HistoryItem *item) {
	if (!item || !isRunning() || _impl->enabledIds.empty()) {
		return;
	}
	const auto history = item->history();
	const auto peer = history ? history->peer.get() : nullptr;
	if (!peer) {
		return;
	}
	const auto nowUtc = QDateTime::currentSecsSinceEpoch();
	const auto msgDate = int64(item->date());
	if (msgDate <= 0 || std::abs(nowUtc - msgDate) > 120) {
		return;
	}
	const auto sender = item->from();
	const auto resp = _impl->callWorker({
		{ u"cmd"_q, u"hook_incoming"_q },
		{ u"peer_id"_q, qint64(peer->id.value) },
		{ u"peer_title"_q, peer->name() },
		{ u"sender_id"_q, qint64(sender ? sender->id.value : 0) },
		{ u"sender_name"_q, sender ? sender->name() : QString() },
		{ u"text"_q, item->originalText().text },
		{ u"is_out"_q, item->out() },
		{ u"date"_q, qint64(msgDate) },
	}, 200);
	if (resp.value(u"ok"_q).toBool()) {
		for (const auto &av : resp.value(u"actions"_q).toArray()) {
			const auto ao = av.toObject();
			if (ao.value(u"type"_q).toString() == u"toast"_q) {
				ShowPluginToast(ao.value(u"text"_q).toString());
			}
		}
	}
}

rpl::producer<> PluginsManager::changed() const {
	return _impl->changed.events();
}

PluginsManager &Plugins() {
	static PluginsManager instance;
	return instance;
}

} // namespace PixelGram
