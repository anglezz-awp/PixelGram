#pragma once

#include <QtCore/QPair>
#include <QtCore/QString>
#include <QtCore/QStringList>
#include <QtCore/QVariant>
#include <vector>

#include "base/basic_types.h"
#include "rpl/event_stream.h"
#include "rpl/producer.h"

class HistoryItem;
class PeerData;

namespace Main {
class Session;
} // namespace Main

namespace PixelGram {

struct PluginSettingItem {
	QString type; // "header" | "switch" | "input" | "selector" | "text" | "divider"
	QString key;
	QString text;
	QString subtext;
	QVariant defaultValue;
	QVariant value;
	std::vector<QString> items;
};

struct PluginSecurityFinding {
	QString severity; // "malicious" | "dangerous" | "warning" | "info"
	QString category; // "code" | "account" | "files" | "device" | "network" | "app" | "stealth"
	QString title;
	QString detail;
};

struct PluginSecurityReport {
	QString filePath;
	QString id;
	QString name;
	QString version;
	QString author;
	QString description;
	QString iconSpec;
	QString iconColor;
	QStringList categories; // "appearance" | "chats" | "media" | "privacy" | "tools" | "integrations" | "fun" | "libraries"
	bool trusted = false;
	QString riskLevel; // "safe" | "warning" | "dangerous" | "malicious"
	QStringList capabilities; // "code" | "account" | "files" | "device" | "network" | "app"
	std::vector<PluginSecurityFinding> findings;
	QString compatibility; // "desktop" | "partial" | "android_only"
	QString compatReason;
	int cooldownSeconds = 0; // 30 for dangerous/malicious
};

struct PluginInfo {
	QString id;
	QString name;
	QString version;
	QString author;
	QString description;
	QString filePath;
	QString iconSpec;
	QString iconColor;
	QStringList categories;
	QString compatibility; // "desktop" | "partial" | "android_only" | "error"
	QString error;
	bool enabled = false;
	bool pinned = false;
	bool loaded = false;
	std::vector<PluginSettingItem> settings;
};

struct PluginSendOutcome {
	bool cancel = false;
	bool modified = false;
	QString newText;
	QStringList toasts;
	std::vector<QPair<int64, QString>> extraSends;
};

class PluginsManager final {
public:
	PluginsManager();
	~PluginsManager();

	void ensureInitialized();

	[[nodiscard]] bool engineEnabled() const;
	void setEngineEnabled(bool enabled);

	[[nodiscard]] bool allowUnknownSources() const;
	void setAllowUnknownSources(bool allow);

	[[nodiscard]] QStringList customCatalogRepos() const;
	bool addCatalogRepo(const QString &url);
	bool removeCatalogRepo(const QString &url);

	[[nodiscard]] bool isRunning() const;
	[[nodiscard]] QString pythonExecutable() const;
	[[nodiscard]] QString customPythonPath() const;
	void setCustomPythonPath(const QString &path);
	[[nodiscard]] QString pythonVersion() const;
	[[nodiscard]] QString lastEngineError() const;

	[[nodiscard]] QString pluginsDir() const;
	[[nodiscard]] QString installedDir() const;
	[[nodiscard]] QString catalogCacheDir() const;

	[[nodiscard]] PluginSecurityReport analyzePluginFile(
		const QString &filePath,
		bool trustedSource) const;

	void restartEngine();
	void reloadPlugins();
	void stopIfIdle();

	[[nodiscard]] const std::vector<PluginInfo> &plugins() const;
	[[nodiscard]] const PluginInfo *findPlugin(const QString &id) const;
	[[nodiscard]] bool isFileNameInstalled(const QString &fileName) const;

	bool setPluginEnabled(const QString &id, bool enabled);
	bool setPluginPinned(const QString &id, bool pinned);
	bool updatePluginSetting(
		const QString &id,
		const QString &key,
		const QVariant &value);
	bool installPluginFromFile(
		const QString &sourcePath,
		QString *outError = nullptr);
	bool registerDownloadedPlugin(const QString &installedFilePath);
	bool uninstallPlugin(const QString &id);

	[[nodiscard]] QStringList recentLogs() const;

	[[nodiscard]] PluginSendOutcome processOutgoingMessage(
		Main::Session *session,
		PeerData *peer,
		const QString &text,
		int64 replyToMsgId = 0);
	void processIncomingMessage(HistoryItem *item);

	[[nodiscard]] rpl::producer<> changed() const;

private:
	struct Impl;
	std::unique_ptr<Impl> _impl;
};

[[nodiscard]] PluginsManager &Plugins();

} // namespace PixelGram
