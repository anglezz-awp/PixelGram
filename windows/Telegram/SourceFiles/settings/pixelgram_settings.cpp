/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "settings/pixelgram_settings.h"
#include "settings/pixelgram_i18n_data.h"
#include "settings/pixelgram_performance.h"
#include "base/random.h"
#include "api/api_common.h"
#include "apiwrap.h"
#include "core/application.h"
#include "core/core_settings.h"
#include "data/data_changes.h"
#include "data/data_session.h"
#include "data/data_user.h"
#include "data/data_chat_filters.h"
#include "data/notify/data_notify_settings.h"
#include "storage/localimageloader.h"
#include "core/application.h"
#include "core/launcher.h"
#include <QtCore/QCryptographicHash>
#include <QtCore/QDateTime>
#include <QtCore/QElapsedTimer>
#include <QtCore/QMutex>
#include <QtCore/QProcess>
#include <QtCore/QStorageInfo>
#include <QtCore/QUrl>
#include <deque>
#include <limits>
#include <set>
#include <unordered_map>
#include <unordered_set>
#include <QtNetwork/QNetworkAccessManager>
#include <QtNetwork/QNetworkReply>
#include <QtNetwork/QNetworkRequest>
#include <QtGui/QClipboard>
#include <QtGui/QDesktopServices>
#include <QtWidgets/QApplication>
#include "main/main_account.h"
#include "main/main_domain.h"
#include "main/main_session.h"
#include "ui/pixelgram_avatar_shapes.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/style/style_core_font.h"
#include "media/clip/media_clip_reader.h"

#include "ui/boxes/confirm_box.h"
#include "ui/basic_click_handlers.h"
#include "ui/layers/generic_box.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/checkbox.h"
#include "ui/widgets/fields/input_field.h"
#include "ui/widgets/fields/password_input.h"
#include "ui/widgets/labels.h"
#include "ui/toast/toast.h"
#include "ui/widgets/discrete_sliders.h"
#include "ui/wrap/vertical_layout.h"
#include "ui/painter.h"
#include "ui/rect.h"
#include "window/window_session_controller.h"
#include "lang/lang_instance.h"
#include "lang/lang_keys.h"
#include "styles/style_layers.h"
#include "styles/style_boxes.h"
#include "styles/style_chat.h"
#include "styles/style_settings.h"
#include "storage/localstorage.h"
#include "history/history.h"
#include "history/history_item.h"
#include "history/view/history_view_element.h"
#include "mainwindow.h"

#include <QtCore/QBuffer>
#include <QtCore/QDateTime>
#include <QtCore/QDir>
#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QHash>
#include <QtCore/QSaveFile>
#include <QtCore/QSet>
#include <QtCore/QTimer>
#include <QtCore/QRegularExpression>
#include <QtCore/QJsonDocument>
#include <QtCore/QJsonArray>
#include <QtCore/QJsonObject>
#include <QtNetwork/QHostAddress>
#include <QtGui/QPainterPath>
#include <QtGui/QLinearGradient>
#include <QtGui/QRadialGradient>
#include <QtGui/QImageReader>
#include <QtGui/QMovie>
#include <QtGui/QMouseEvent>
#include <QtWidgets/QFileDialog>
#include <cmath>
#include <cstring>
#include <unordered_map>
#include <unordered_set>

#if __has_include("settings/pixelgram_firebase_local.h")
#include "settings/pixelgram_firebase_local.h"
#endif

#ifndef PIXELGRAM_FIREBASE_PROJECT_ID
#define PIXELGRAM_FIREBASE_PROJECT_ID "pixelgram-2f56b"
#endif

#ifndef PIXELGRAM_FIREBASE_API_KEY
#define PIXELGRAM_FIREBASE_API_KEY ""
#endif
#include <algorithm>
#include <cstring>

#ifdef Q_OS_WIN
#include <windows.h>
#include <dpapi.h>
#endif

namespace Ui::Text {
void SetAutoRevealSpoilers(bool enabled);
} // namespace Ui::Text

namespace PixelGram {
namespace {

Config globalConfig;
rpl::variable<bool> liteMode = false;
bool initialSetupDone = false;
bool loaded = false;

QString ConfigFilePath() {
	return cWorkingDir() + u"tdata/pixelgram_settings.json"_q;
}

QString SpyArchiveFilePath() {
	return cWorkingDir() + u"tdata/pixelgram_spy_archive.json"_q;
}

std::vector<SpyArchiveEntry> gSpyArchive;
bool gSpyArchiveLoaded = false;
bool gSpyArchiveDecryptFailed = false;
bool gSpySaveScheduled = false;

constexpr auto kMaxSpyArchiveEntries = 500;
constexpr auto kMaxConfigImportBytes = 2 * 1024 * 1024;
constexpr auto kMaxSpyImportBytes = 4 * 1024 * 1024;
constexpr auto kMaxSpyTextLen = 4000;
constexpr auto kMaxSpyTitleLen = 256;
constexpr auto kMaxWhitelistEntries = 500;
constexpr char kSpyMagic[8] = { 'P', 'G', 'S', 'P', 'Y', '1', '\0', '\0' };

QByteArray EncryptSpyArchiveBytes(const QByteArray &plain) {
#ifdef Q_OS_WIN
	DATA_BLOB inBlob{};
	inBlob.pbData = reinterpret_cast<BYTE*>(const_cast<char*>(plain.constData()));
	inBlob.cbData = static_cast<DWORD>(plain.size());
	DATA_BLOB outBlob{};
	if (CryptProtectData(
			&inBlob,
			L"PixelGramSpyArchive",
			nullptr,
			nullptr,
			nullptr,
			CRYPTPROTECT_UI_FORBIDDEN,
			&outBlob)) {
		QByteArray result;
		result.reserve(int(sizeof(kSpyMagic) + outBlob.cbData));
		result.append(kSpyMagic, int(sizeof(kSpyMagic)));
		result.append(reinterpret_cast<const char*>(outBlob.pbData), int(outBlob.cbData));
		LocalFree(outBlob.pbData);
		return result;
	}
	return QByteArray();
#else
	return plain;
#endif
}

bool DecryptSpyArchiveBytes(const QByteArray &raw, QByteArray &outPlain) {
#ifdef Q_OS_WIN
	if (raw.size() <= int(sizeof(kSpyMagic))) {
		return false;
	}
	const auto payload = raw.constData() + sizeof(kSpyMagic);
	const auto payloadSize = raw.size() - int(sizeof(kSpyMagic));
	DATA_BLOB inBlob{};
	inBlob.pbData = reinterpret_cast<BYTE*>(const_cast<char*>(payload));
	inBlob.cbData = static_cast<DWORD>(payloadSize);
	DATA_BLOB outBlob{};
	if (CryptUnprotectData(
			&inBlob,
			nullptr,
			nullptr,
			nullptr,
			nullptr,
			CRYPTPROTECT_UI_FORBIDDEN,
			&outBlob)) {
		outPlain = QByteArray(reinterpret_cast<const char*>(outBlob.pbData), int(outBlob.cbData));
		LocalFree(outBlob.pbData);
		return true;
	}
	return false;
#else
	outPlain = raw;
	return true;
#endif
}

void WriteSpyArchiveNow() {
	gSpySaveScheduled = false;
	if (gSpyArchiveDecryptFailed) {
		return;
	}
	QJsonArray arr;
	for (const auto &e : gSpyArchive) {
		QJsonObject obj;
		obj["peerId"] = QString::number(e.peerId);
		obj["msgId"] = static_cast<double>(e.msgId);
		obj["peerTitle"] = e.peerTitle;
		obj["senderName"] = e.senderName;
		obj["text"] = e.text;
		obj["deletedAt"] = static_cast<double>(e.deletedAt);
		obj["kind"] = static_cast<int>(e.kind);
		arr.append(obj);
	}
	QJsonObject root;
	root["format"] = u"pixelgram-spy-backup"_q;
	root["version"] = 2;
	root["entries"] = arr;

	const auto plain = QJsonDocument(root).toJson(QJsonDocument::Compact);
	const auto data = EncryptSpyArchiveBytes(plain);
	if (data.isEmpty()) {
		return;
	}
	QSaveFile file(SpyArchiveFilePath());
	if (file.open(QIODevice::WriteOnly)) {
		if (file.write(data) == data.size()) {
			file.commit();
		}
	}
}

void ScheduleSaveSpyArchive() {
	if (gSpySaveScheduled || gSpyArchiveDecryptFailed) {
		return;
	}
	gSpySaveScheduled = true;
	QTimer::singleShot(500, [] {
		if (gSpySaveScheduled && Core::Application::exists()) {
			WriteSpyArchiveNow();
		}
	});
}

void SaveSpyArchive() {
	WriteSpyArchiveNow();
}

void EnsureSpyArchiveLoaded() {
	if (gSpyArchiveLoaded) {
		return;
	}
	gSpyArchiveLoaded = true;
	QFile file(SpyArchiveFilePath());
	if (!file.open(QIODevice::ReadOnly)) {
		return;
	}
	if (file.size() > 16 * 1024 * 1024) {
		file.close();
		gSpyArchiveDecryptFailed = true;
		return;
	}
	const auto raw = file.readAll();
	file.close();
	if (raw.isEmpty()) {
		return;
	}
	QByteArray plain;
	auto migratedFromPlaintext = false;
	if (raw.size() >= int(sizeof(kSpyMagic))
		&& std::memcmp(raw.constData(), kSpyMagic, sizeof(kSpyMagic)) == 0) {
		if (!DecryptSpyArchiveBytes(raw, plain)) {
			gSpyArchiveDecryptFailed = true;
			return;
		}
	} else if (raw.trimmed().startsWith('{')) {
		plain = raw;
		migratedFromPlaintext = true;
	} else {
		gSpyArchiveDecryptFailed = true;
		return;
	}
	const auto doc = QJsonDocument::fromJson(plain);
	if (!doc.isObject()) {
		return;
	}
	const auto arr = doc.object()["entries"].toArray();
	gSpyArchive.clear();
	gSpyArchive.reserve(std::min(int(arr.size()), kMaxSpyArchiveEntries));
	for (const auto &val : arr) {
		if (int(gSpyArchive.size()) >= kMaxSpyArchiveEntries) {
			break;
		}
		const auto obj = val.toObject();
		SpyArchiveEntry e;
		e.peerId = obj["peerId"].toString().toULongLong();
		e.msgId = static_cast<int64>(obj["msgId"].toDouble());
		e.peerTitle = obj["peerTitle"].toString().left(kMaxSpyTitleLen);
		e.senderName = obj["senderName"].toString().left(kMaxSpyTitleLen);
		e.text = obj["text"].toString().left(kMaxSpyTextLen);
		e.deletedAt = static_cast<int64>(obj["deletedAt"].toDouble());
		e.kind = static_cast<SpyEntryKind>(std::clamp(obj["kind"].toInt(0), 0, 2));
		if (!e.text.isEmpty() || !e.peerTitle.isEmpty()) {
			auto dup = false;
			for (const auto &cur : gSpyArchive) {
				if (cur.peerId == e.peerId
					&& cur.msgId == e.msgId
					&& cur.kind == e.kind
					&& e.msgId != 0
					&& cur.text == e.text) {
					dup = true;
					break;
				}
				if (cur.kind == e.kind
					&& !e.text.isEmpty()
					&& cur.text == e.text
					&& std::abs(cur.deletedAt - e.deletedAt) <= 5) {
					dup = true;
					break;
				}
			}
			if (!dup) {
				gSpyArchive.push_back(std::move(e));
			}
		}
	}
	PruneSpyArchive();
	if (migratedFromPlaintext) {
		WriteSpyArchiveNow();
	}
}

// ------------------ M3 Card Widget ------------------
class CardWidget : public Ui::VerticalLayout {
public:
	CardWidget(QWidget *parent) : Ui::VerticalLayout(parent) {
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		p.setRenderHint(QPainter::Antialiasing);
		const auto &roles = CurrentM3Roles();
		p.setPen(Qt::NoPen);
		p.setBrush(roles.surfaceContainerLow);
		p.drawRoundedRect(rect(), 16., 16.);
	}
};

// ------------------ M3 Segmented Pill Tabs ------------------
class M3SegmentedTabs : public Ui::RpWidget {
public:
	M3SegmentedTabs(QWidget *parent, const std::vector<QString> &tabs)
	: RpWidget(parent)
	, _tabs(tabs) {
		resize(460, 44);
		setMouseTracking(true);
	}

	void setChangedCallback(Fn<void(int)> callback) {
		_callback = std::move(callback);
	}

	void setActiveTab(int index) {
		if (index >= 0 && index < int(_tabs.size()) && _active != index) {
			_active = index;
			update();
		}
	}

	[[nodiscard]] int activeTab() const {
		return _active;
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		p.setRenderHint(QPainter::Antialiasing);
		p.setRenderHint(QPainter::TextAntialiasing);

		const auto count = int(_tabs.size());
		if (count <= 0) return;

		const auto marginH = 16;
		const auto h = 36;
		const auto y = (height() - h) / 2;
		const auto totalW = width() - marginH * 2;
		const auto tabW = float(totalW) / count;

		const auto &roles = CurrentM3Roles();

		// Track
		p.setPen(Qt::NoPen);
		p.setBrush(roles.surfaceContainer);
		p.drawRoundedRect(QRectF(marginH, y, totalW, h), h / 2.0, h / 2.0);

		p.setFont(st::semiboldFont->f);

		for (int i = 0; i < count; ++i) {
			const auto tabRect = QRectF(marginH + i * tabW, y, tabW, h);
			if (i == _active) {
				p.setPen(Qt::NoPen);
				p.setBrush(roles.secondaryContainer);
				p.drawRoundedRect(tabRect.adjusted(2, 2, -2, -2), (h - 4) / 2.0, (h - 4) / 2.0);
				p.setPen(roles.onSecondaryContainer);
			} else {
				if (i == _hovered) {
					p.setPen(Qt::NoPen);
					auto hoverBg = roles.surfaceContainerHighest;
					hoverBg.setAlpha(120);
					p.setBrush(hoverBg);
					p.drawRoundedRect(tabRect.adjusted(2, 2, -2, -2), (h - 4) / 2.0, (h - 4) / 2.0);
				}
				p.setPen(roles.onSurfaceVariant);
			}
			p.drawText(tabRect, Qt::AlignCenter, _tabs[i]);
		}
	}

	void mousePressEvent(QMouseEvent *e) override {
		const auto count = int(_tabs.size());
		if (count <= 0) return;
		const auto marginH = 16;
		const auto totalW = width() - marginH * 2;
		const auto tabW = float(totalW) / count;
		const auto clickX = e->pos().x() - marginH;
		if (clickX >= 0 && clickX < totalW) {
			const auto idx = std::clamp(int(clickX / tabW), 0, count - 1);
			if (idx != _active) {
				_active = idx;
				update();
				if (_callback) {
					_callback(_active);
				}
			}
		}
	}

	void mouseMoveEvent(QMouseEvent *e) override {
		const auto count = int(_tabs.size());
		if (count <= 0) return;
		const auto marginH = 16;
		const auto totalW = width() - marginH * 2;
		const auto tabW = float(totalW) / count;
		const auto clickX = e->pos().x() - marginH;
		int newHovered = -1;
		if (clickX >= 0 && clickX < totalW) {
			newHovered = std::clamp(int(clickX / tabW), 0, count - 1);
		}
		if (newHovered != _hovered) {
			_hovered = newHovered;
			update();
		}
	}

	void leaveEventHook(QEvent *e) override {
		_hovered = -1;
		update();
	}

private:
	std::vector<QString> _tabs;
	int _active = 0;
	int _hovered = -1;
	Fn<void(int)> _callback;
};

// ------------------ Avatar Preview Widget ------------------
class AvatarPreviewWidget : public Ui::RpWidget {
public:
	AvatarPreviewWidget(QWidget *parent) : RpWidget(parent) {
		resize(428, 92);
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		p.setRenderHint(QPainter::Antialiasing);

		const auto size = 68;
		const auto rect = QRect((width() - size) / 2, (height() - size) / 2, size, size);
		const auto &cfg = CurrentConfig();
		const auto path = AvatarShapePath(QRectF(rect), cfg.avatarShape, cfg.avatarCornerRadius);

		p.save();
		p.setClipPath(path);
		QLinearGradient grad(rect.topLeft(), rect.bottomRight());
		grad.setColorAt(0.0, QColor(0x33, 0x90, 0xec));
		grad.setColorAt(1.0, QColor(0x7a, 0xa5, 0xeb));
		p.fillRect(rect, grad);

		p.setFont(st::msgServiceFont->f);
		p.setPen(QColor(0xff, 0xff, 0xff));
		p.drawText(rect, Qt::AlignCenter, "PG");
		p.restore();
	}
};

// ------------------ Bubble Preview Widget ------------------
class BubblePreviewWidget : public Ui::RpWidget {
public:
	BubblePreviewWidget(QWidget *parent) : RpWidget(parent) {
		resize(428, 108);
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		p.setRenderHint(QPainter::Antialiasing);

		const auto &cfg = CurrentConfig();
		const auto radius = (cfg.messageBubbleRadius > 0)
			? cfg.messageBubbleRadius
			: 16;
		const auto tailRadius = cfg.removeMessageTail ? radius : 2;

		// Incoming bubble (left)
		{
			QRect inRect(16, 10, 200, 38);
			QPainterPath inPath;
			inPath.moveTo(inRect.left() + radius, inRect.top());
			inPath.lineTo(inRect.right() - radius, inRect.top());
			inPath.quadTo(inRect.right(), inRect.top(), inRect.right(), inRect.top() + radius);
			inPath.lineTo(inRect.right(), inRect.bottom() - radius);
			inPath.quadTo(inRect.right(), inRect.bottom(), inRect.right() - radius, inRect.bottom());
			inPath.lineTo(inRect.left() + tailRadius, inRect.bottom());
			inPath.quadTo(inRect.left(), inRect.bottom(), inRect.left(), inRect.bottom() - tailRadius);
			inPath.lineTo(inRect.left(), inRect.top() + radius);
			inPath.quadTo(inRect.left(), inRect.top(), inRect.left() + radius, inRect.top());

			p.fillPath(inPath, QColor(0x28, 0x2e, 0x33));
			p.setPen(QColor(0xff, 0xff, 0xff));
			p.setFont(st::normalFont->f);
			p.drawText(inRect.adjusted(14, 0, -14, 0), Qt::AlignLeft | Qt::AlignVCenter, "PixelGram Incoming");
		}

		// Outgoing bubble (right)
		{
			QRect outRect(width() - 216, 56, 200, 38);
			QPainterPath outPath;
			outPath.moveTo(outRect.left() + radius, outRect.top());
			outPath.lineTo(outRect.right() - radius, outRect.top());
			outPath.quadTo(outRect.right(), outRect.top(), outRect.right(), outRect.top() + radius);
			outPath.lineTo(outRect.right(), outRect.bottom() - tailRadius);
			outPath.quadTo(outRect.right(), outRect.bottom(), outRect.right() - tailRadius, outRect.bottom());
			outPath.lineTo(outRect.left() + radius, outRect.bottom());
			outPath.quadTo(outRect.left(), outRect.bottom(), outRect.left(), outRect.bottom() - radius);
			outPath.lineTo(outRect.left(), outRect.top() + radius);
			outPath.quadTo(outRect.left(), outRect.top(), outRect.left() + radius, outRect.top());

			const auto &roles = CurrentM3Roles();
			p.fillPath(outPath, roles.primary);
			p.setPen(roles.onPrimary);
			p.setFont(st::normalFont->f);
			p.drawText(outRect.adjusted(14, 0, -14, 0), Qt::AlignLeft | Qt::AlignVCenter, "PixelGram Outgoing");
		}
	}
};

} // namespace

Config &CurrentConfig() {
	if (!loaded) {
		LoadConfig();
	}
	return globalConfig;
}

bool LiteMode() {
	return liteMode.current();
}

rpl::producer<bool> LiteModeValue() {
	(void)CurrentConfig();
	return liteMode.value();
}

void SetLiteMode(bool enabled) {
	(void)CurrentConfig();
	if (LiteMode() == enabled) {
		return;
	}
	liteMode = enabled;
	SaveConfig();
}

bool InitialSetupDone() {
	(void)CurrentConfig();
	return initialSetupDone;
}

void FinishInitialSetup() {
	initialSetupDone = true;
	SaveConfig();
}

void SaveConfig() {
	QJsonObject root;
	const auto &cfg = CurrentConfig();
	Ui::Text::SetAutoRevealSpoilers(cfg.autoRevealSpoilers);

	root["liteMode"] = LiteMode();
	root["initialSetupDone"] = initialSetupDone;

	// Base / Spy Mode
	root["antiDelete"] = cfg.antiDelete;
	root["antiDeleteMark"] = static_cast<int>(cfg.antiDeleteMark);
	root["antiDeleteCustomMark"] = cfg.antiDeleteCustomMark;
	root["antiDeleteMarkColor"] = static_cast<double>(cfg.antiDeleteMarkColor);
	root["saveMessageRevisions"] = cfg.saveMessageRevisions;
	root["spyAutoCleanDays"] = cfg.spyAutoCleanDays;
	root["bypassProtection"] = cfg.bypassProtection;
	root["deletedMessagesHidden"] = cfg.deletedMessagesHidden;
	root["blurMediaBackground"] = cfg.blurMediaBackground;

	// Ghost Mode
	root["ghostMode"] = cfg.ghostMode;
	root["dontReadMessages"] = cfg.dontReadMessages;
	root["dontReadStories"] = cfg.dontReadStories;
	root["dontSendOnline"] = cfg.dontSendOnline;
	root["dontSendTyping"] = cfg.dontSendTyping;
	root["hideTyping"] = cfg.hideTyping;
	root["goOfflineAutomatically"] = cfg.goOfflineAutomatically;
	root["storyGhostAlert"] = cfg.storyGhostAlert;

	// Other
	root["localPremium"] = cfg.localPremium;
	root["disableAds"] = cfg.disableAds;
	root["localColorIndex"] = cfg.localColorIndex;
	root["localBackgroundEmojiId"] = qint64(cfg.localBackgroundEmojiId);
	root["localProfileColorIndex"] = cfg.localProfileColorIndex;
	root["localProfileBackgroundEmojiId"] = qint64(cfg.localProfileBackgroundEmojiId);
	root["localEmojiStatusId"] = qint64(cfg.localEmojiStatusId);

	// Appearance & M3
	root["avatarShape"] = static_cast<int>(cfg.avatarShape);
	root["avatarCornerRadius"] = cfg.avatarCornerRadius;
	root["singleCornerRadius"] = cfg.singleCornerRadius;
	root["disableCustomBackgrounds"] = cfg.disableCustomBackgrounds;
	root["hidePremiumStatuses"] = cfg.hidePremiumStatuses;
	root["monospaceFont"] = cfg.monospaceFont;
	root["hideAllChatsTab"] = cfg.hideAllChatsTab;
	root["trayGhostMode"] = cfg.trayGhostMode;
	root["monochromeTrayIcon"] = Core::App().settings().trayIconMonochrome();
	root["trayStreamerMode"] = cfg.trayStreamerMode;
	root["streamerModeActive"] = cfg.streamerModeActive;
	root["drawerMyProfile"] = cfg.drawerMyProfile;
	root["drawerNewGroup"] = cfg.drawerNewGroup;
	root["drawerNewChannel"] = cfg.drawerNewChannel;
	root["drawerContacts"] = cfg.drawerContacts;
	root["drawerCalls"] = cfg.drawerCalls;
	root["drawerSavedMessages"] = cfg.drawerSavedMessages;
	root["drawerNightMode"] = cfg.drawerNightMode;
	root["drawerGhostMode"] = cfg.drawerGhostMode;
	root["drawerStreamerMode"] = cfg.drawerStreamerMode;

	// Chats
	root["showOnlyAddedStickers"] = cfg.showOnlyAddedStickers;
	root["unlimitedRecentStickers"] = cfg.unlimitedRecentStickers;
	root["hideReactionsBar"] = cfg.hideReactionsBar;
	root["hideReactionsUnderMessage"] = cfg.hideReactionsUnderMessage;
	root["hideReactionsAnimations"] = cfg.hideReactionsAnimations;
	root["channelBottomAction"] = static_cast<int>(cfg.channelBottomAction);
	root["quickAdminShortcuts"] = cfg.quickAdminShortcuts;
	root["disableGreetingSticker"] = cfg.disableGreetingSticker;
	root["menuMessageShot"] = static_cast<int>(cfg.menuMessageShot);
	root["replaceWithIcons"] = cfg.replaceWithIcons;
	root["removeMessageTail"] = cfg.removeMessageTail;
	root["hideSideShareButton"] = cfg.hideSideShareButton;
	root["disableColorfulReplies"] = cfg.disableColorfulReplies;
	root["translucentDeletedMessages"] = cfg.translucentDeletedMessages;
	root["autoRevealSpoilers"] = cfg.autoRevealSpoilers;
	root["unlimitedPinnedChats"] = cfg.unlimitedPinnedChats;
	root["dmStreaksEnabled"] = cfg.dmStreaksEnabled;
	root["videoLoopEnabled"] = cfg.videoLoopEnabled;
	root["messageBubbleRadius"] = cfg.messageBubbleRadius;
	root["menuReactions"] = static_cast<int>(cfg.menuReactions);
	root["menuViews"] = static_cast<int>(cfg.menuViews);
	root["menuHideLocally"] = static_cast<int>(cfg.menuHideLocally);
	root["menuUserMessages"] = static_cast<int>(cfg.menuUserMessages);
	root["menuDetails"] = static_cast<int>(cfg.menuDetails);
	root["menuRepeat"] = static_cast<int>(cfg.menuRepeat);
	root["showAttachButton"] = cfg.showAttachButton;
	root["showCommandsButton"] = cfg.showCommandsButton;
	root["showTtlButton"] = cfg.showTtlButton;
	root["showEmojiButton"] = cfg.showEmojiButton;
	root["showVoiceButton"] = cfg.showVoiceButton;
	root["showGiftButton"] = cfg.showGiftButton;
	root["uiSounds"] = cfg.uiSounds;
	root["dynamicVoiceMorph"] = cfg.dynamicVoiceMorph;
	root["typingAnimation"] = cfg.typingAnimation;
	root["animTouRipples"] = cfg.animTouRipples;
	root["smoothInertialScroll"] = cfg.smoothInertialScroll;
	root["animSlidingPill"] = cfg.animSlidingPill;
	root["animSpringMessages"] = cfg.animSpringMessages;
	root["animReactionBounce"] = cfg.animReactionBounce;
	root["animSoftReveal"] = cfg.animSoftReveal;
	root["animChatTransitions"] = cfg.animChatTransitions;
	root["openAttachOnHover"] = cfg.openAttachOnHover;
	root["openEmojiOnHover"] = cfg.openEmojiOnHover;

	// Webview
	root["spoofWebviewAsAndroid"] = cfg.spoofWebviewAsAndroid;
	root["increaseWebviewHeight"] = cfg.increaseWebviewHeight;
	root["increaseWebviewWidth"] = cfg.increaseWebviewWidth;

	// Ghost Extensions
	root["markReadAfterAction"] = cfg.markReadAfterAction;

	// Profile & UI
	root["showPeerId"] = cfg.showPeerId;

	// Confirmations & Extras
	root["stickerConfirmation"] = cfg.stickerConfirmation;
	root["voiceConfirmation"] = cfg.voiceConfirmation;
	root["roundConfirmation"] = cfg.roundConfirmation;
	root["confirmCalls"] = cfg.confirmCalls;
	root["timeWithSeconds"] = cfg.timeWithSeconds;
	root["alwaysSendHdPhotos"] = cfg.alwaysSendHdPhotos;
	root["showOnlineStatusInDialogs"] = cfg.showOnlineStatusInDialogs;

	// Link Guard
	root["linkGuardCheckEnabled"] = cfg.linkGuardCheckEnabled;
	root["linkGuardShowMode"] = cfg.linkGuardShowMode;
	root["linkGuardExpandShort"] = cfg.linkGuardExpandShort;
	root["linkGuardCheckAge"] = cfg.linkGuardCheckAge;
	root["linkGuardCleanOnOpen"] = cfg.linkGuardCleanOnOpen;
	root["linkGuardCleanOutgoing"] = cfg.linkGuardCleanOutgoing;
	root["linkGuardAggressive"] = cfg.linkGuardAggressive;
	root["linkGuardUseDatabase"] = cfg.linkGuardUseDatabase;
	{
		QJsonArray wl;
		for (const auto &d : cfg.linkGuardWhitelist) wl.append(d);
		root["linkGuardWhitelist"] = wl;
	}
	root["linkGuardStatsCleaned"] = static_cast<double>(cfg.linkGuardStatsCleaned);
	root["linkGuardStatsWarned"] = static_cast<double>(cfg.linkGuardStatsWarned);
	root["linkGuardDbBuilt"] = cfg.linkGuardDbBuilt;
	root["linkGuardDbEntries"] = cfg.linkGuardDbEntries;
	root["linkGuardDbCheckedAt"] = static_cast<double>(cfg.linkGuardDbCheckedAt);

	root["m3SeedColor"] = static_cast<double>(cfg.m3SeedColor);
	root["m3ColorSchemeVariant"] = M3VariantToString(cfg.m3ColorSchemeVariant);
	root["m3ContrastLevel"] = cfg.m3ContrastLevel;
	root["classicTelegramSettings"] = cfg.classicTelegramSettings;
	root["materialChatList"] = cfg.materialChatList;
	root["materialChats"] = cfg.materialChats;
	root["materialProfile"] = cfg.materialProfile;
	root["materialSidebar"] = cfg.materialSidebar;
	root["materialQrCode"] = cfg.materialQrCode;
	root["materialPalette"] = cfg.materialPalette;
	root["chatBgMode"] = cfg.chatBgMode;
	root["chatBgImagePath"] = cfg.chatBgImagePath;
	root["snowInDialogs"] = cfg.snowInDialogs;
	root["snowInChat"] = cfg.snowInChat;
	root["snowParticleStyle"] = cfg.snowParticleStyle;
	root["hideVoiceTranscriptionInDialogs"] = cfg.hideVoiceTranscriptionInDialogs;
	root["collapseVoiceTranscripts"] = cfg.collapseVoiceTranscripts;
	root["boostNetworkSpeed"] = cfg.boostNetworkSpeed;
	root["dialogsHeaderTitleMode"] = cfg.dialogsHeaderTitleMode;
	root["dialogsHeaderCustomTitle"] = cfg.dialogsHeaderCustomTitle;
	root["chatMenuShowDeleted"] = cfg.chatMenuShowDeleted;
	root["chatMenuShowLock"] = cfg.chatMenuShowLock;
	root["chatLockPinHash"] = cfg.chatLockPinHash;
	root["chatLockPinSalt"] = cfg.chatLockPinSalt;
	root["chatLockType"] = cfg.chatLockType;
	root["chatLockOnBackground"] = cfg.chatLockOnBackground;
	root["chatLockAutoLockMs"] = qint64(cfg.chatLockAutoLockMs);
	{
		QJsonArray lockedArr;
		for (const auto id : cfg.lockedChatIds) {
			if (id != 0) {
				lockedArr.append(QString::number(id));
			}
		}
		root["lockedChatIds"] = lockedArr;
	}
	root["autoCheckUpdates"] = cfg.autoCheckUpdates;
	root["ignoredUpdateTag"] = cfg.ignoredUpdateTag;
	root["snoozedUpdateTag"] = cfg.snoozedUpdateTag;
	root["snoozeUpdateLaunches"] = cfg.snoozeUpdateLaunches;
	root["installedUpdateTag"] = cfg.installedUpdateTag;
	root["installedAssetSha256"] = cfg.installedAssetSha256;

	root["pixelgramBadgeEnabled"] = cfg.pixelgramBadgeEnabled;
	root["pixelgramBadgeStyle"] = cfg.pixelgramBadgeStyle;
	root["profileBannerType"] = cfg.profileBannerType;
	root["profileBannerColor"] = static_cast<double>(cfg.profileBannerColor);
	root["profileBannerColor2"] = static_cast<double>(cfg.profileBannerColor2);
	root["profileBannerPattern"] = cfg.profileBannerPattern;
	root["profileBannerLocalPath"] = cfg.profileBannerLocalPath;
	root["profileBannerUpdatedAt"] = static_cast<double>(cfg.profileBannerUpdatedAt);
	root["firebaseRefreshToken"] = cfg.firebaseRefreshToken;
	root["firebaseUid"] = cfg.firebaseUid;

	root["wsProxyEnabled"] = cfg.wsProxyEnabled;
	root["wsProxyPort"] = cfg.wsProxyPort;
	root["wsProxySecret"] = cfg.wsProxySecret;
	root["wsProxyDisableTls"] = cfg.wsProxyDisableTls;
	root["wsProxyCustomDomain"] = cfg.wsProxyCustomDomain;
	root["wsProxyConnectTimeoutMs"] = cfg.wsProxyConnectTimeoutMs;

	// Auto-Reply
	root["autoReplyEnabled"] = cfg.autoReplyEnabled;
	root["autoReplyCooldownMinutes"] = cfg.autoReplyCooldownMinutes;
	root["autoReplyDelaySeconds"] = cfg.autoReplyDelaySeconds;
	root["autoReplyIgnoreBots"] = cfg.autoReplyIgnoreBots;
	root["autoReplyIgnoreMuted"] = cfg.autoReplyIgnoreMuted;
	root["autoReplyQuoteMessage"] = cfg.autoReplyQuoteMessage;
	{
		QJsonArray rulesArr;
		for (const auto &rule : cfg.autoReplyRules) {
			QJsonObject o;
			o["id"] = rule.id;
			o["enabled"] = rule.enabled;
			o["name"] = rule.name;
			o["replyText"] = rule.replyText;
			o["scheduleEnabled"] = rule.scheduleEnabled;
			o["startMinute"] = rule.startMinute;
			o["endMinute"] = rule.endMinute;
			o["daysMask"] = rule.daysMask;
			o["userMode"] = rule.userMode;
			o["users"] = rule.users;
			o["matchMode"] = rule.matchMode;
			o["keywords"] = rule.keywords;
			rulesArr.append(o);
		}
		root["autoReplyRules"] = rulesArr;
	}

	QSaveFile file(ConfigFilePath());
	if (file.open(QIODevice::WriteOnly)) {
		const auto data = QJsonDocument(root).toJson(QJsonDocument::Indented);
		if (file.write(data) == data.size()) {
			file.commit();
		}
	}
}

bool IsRussian() {
	return ActiveLangCode() == u"ru"_q;
}

QString ActiveLangCode() {
	const auto id = Lang::GetInstance().id().toLower();
	if (id == u"ru"_q || id.startsWith(u"ru-"_q) || id.startsWith(u"ru_"_q)) return u"ru"_q;
	if (id == u"uk"_q || id.startsWith(u"uk-"_q) || id.startsWith(u"uk_"_q) || id == u"ua"_q) return u"uk"_q;
	if (id == u"be"_q || id.startsWith(u"be-"_q) || id.startsWith(u"be_"_q) || id == u"by"_q) return u"be"_q;
	if (id == u"kk"_q || id.startsWith(u"kk-"_q) || id.startsWith(u"kk_"_q) || id == u"kz"_q) return u"kk"_q;
	if (id == u"uz"_q || id.startsWith(u"uz-"_q) || id.startsWith(u"uz_"_q)) return u"uz"_q;
	if (id == u"az"_q || id.startsWith(u"az-"_q) || id.startsWith(u"az_"_q)) return u"az"_q;
	if (id == u"de"_q || id.startsWith(u"de-"_q) || id.startsWith(u"de_"_q)) return u"de"_q;
	if (id == u"es"_q || id.startsWith(u"es-"_q) || id.startsWith(u"es_"_q)) return u"es"_q;
	if (id == u"fr"_q || id.startsWith(u"fr-"_q) || id.startsWith(u"fr_"_q)) return u"fr"_q;
	if (id == u"pt"_q || id.startsWith(u"pt-"_q) || id.startsWith(u"pt_"_q)) return u"pt"_q;
	if (id == u"tr"_q || id.startsWith(u"tr-"_q) || id.startsWith(u"tr_"_q)) return u"tr"_q;
	return u"en"_q;
}

namespace {

int ActiveLangIndex() {
	const auto l = ActiveLangCode();
	if (l == u"ru"_q) return 0;
	if (l == u"en"_q) return 1;
	if (l == u"uk"_q) return 2;
	if (l == u"be"_q) return 3;
	if (l == u"kk"_q) return 4;
	if (l == u"uz"_q) return 5;
	if (l == u"az"_q) return 6;
	if (l == u"de"_q) return 7;
	if (l == u"es"_q) return 8;
	if (l == u"fr"_q) return 9;
	if (l == u"pt"_q) return 10;
	if (l == u"tr"_q) return 11;
	return 1;
}

struct I18nEntry {
	const char *key;
	const char *v[12]; // ru, en, uk, be, kk, uz, az, de, es, fr, pt, tr
};

const I18nEntry kI18nTable[] = {
	{ "back", { "Назад", "Back", "Назад", "Назад", "Артқа", "Orqaga", "Geri", "Zurück", "Atrás", "Retour", "Voltar", "Geri" } },
	{ "cancel", { "Отмена", "Cancel", "Скасувати", "Адмяніць", "Бас тарту", "Bekor qilish", "Ləğv et", "Abbrechen", "Cancelar", "Annuler", "Cancelar", "İptal" } },
	{ "save", { "Сохранить", "Save", "Зберегти", "Захаваць", "Сақтау", "Saqlash", "Saxla", "Speichern", "Guardar", "Enregistrer", "Salvar", "Kaydet" } },
	{ "close", { "Закрыть", "Close", "Закрити", "Закрыць", "Жабу", "Yopish", "Bağla", "Schließen", "Cerrar", "Fermer", "Fechar", "Kapat" } },
	{ "confirm", { "Подтвердить", "Confirm", "Підтвердити", "Пацвердзіць", "Растау", "Tasdiqlash", "Təsdiqlə", "Bestätigen", "Confirmar", "Confirmer", "Confirmar", "Onayla" } },
	{ "pg_off", { "Выкл", "Off", "Вимк", "Выкл", "Өшірулі", "O'chiq", "Sönülü", "Aus", "Desact.", "Désact.", "Desl.", "Kapalı" } },
	{ "locked_chat", { "Заблокированный чат", "Locked chat", "Заблокований чат", "Заблакіраваны чат", "Құлыпталған чат", "Qulflangan chat", "Kilidlənmiş çat", "Gesperrter Chat", "Chat bloqueado", "Discussion verrouillée", "Conversa bloqueada", "Kilitli sohbet" } },
	{ "unlock_chat", { "Разблокировка чата", "Unlock chat", "Розблокування чату", "Разблакіроўка чата", "Чатты ашу", "Chatni ochish", "Çatı aç", "Chat entsperren", "Desbloquear chat", "Déverrouiller le chat", "Desbloquear conversa", "Sohbet kilidini aç" } },
	{ "lock_chat_action", { "Заблокировать чат", "Lock chat", "Заблокувати чат", "Заблакіраваць чат", "Чатты құлыптау", "Chatni qulflash", "Çatı kilidlə", "Chat sperren", "Bloquear chat", "Verrouiller le chat", "Bloquear conversa", "Sohbeti kilitle" } },
	{ "unlock_chat_action", { "Снять блокировку", "Unlock chat", "Зняти блокування", "Зняць блакіроўку", "Құлыпты алу", "Qulfni ochish", "Kilidi aç", "Sperre aufheben", "Quitar bloqueo", "Déverrouiller", "Desbloquear", "Kilidi kaldır" } },
	{ "chat_lock_title", { "Блокировка чатов", "Chat lock", "Блокування чатів", "Блакіроўка чатаў", "Чаттарды құлыптау", "Chatlarni qulflash", "Çat kilidi", "Chat-Sperre", "Bloqueo de chats", "Verrouillage des chats", "Bloqueio de conversas", "Sohbet kilidi" } },
	{ "chat_lock_sub", { "PIN или пароль на отдельные чаты", "PIN or password for individual chats", "PIN або пароль на окремі чати", "PIN ці пароль на асобныя чаты", "Жеке чаттарға PIN немесе құпия сөз", "Alohida chatlar uchun PIN yoki parol", "Ayrı çatlar üçün PIN və ya şifrə", "PIN oder Passwort für einzelne Chats", "PIN o contraseña para chats", "Code ou mot de passe par chat", "PIN ou senha por conversa", "Sohbet bazlı PIN veya şifre" } },
	{ "choose_lock_type", { "Тип код-пароля", "Passcode type", "Тип код-пароля", "Тып код-пароля", "Код-пароль түрі", "Kod-parol turi", "Kod növü", "Passcode-Typ", "Tipo de bloqueo", "Type de code", "Tipo de bloqueio", "Kilit türü" } },
	{ "type_pin4", { "PIN (4 цифры)", "PIN (4 digits)", "PIN (4 цифри)", "PIN (4 лічбы)", "PIN (4 сан)", "PIN (4 raqam)", "PIN (4 rəqəm)", "PIN (4 Ziffern)", "PIN (4 dígitos)", "PIN (4 chiffres)", "PIN (4 dígitos)", "PIN (4 hane)" } },
	{ "type_pin6", { "PIN (6 цифр)", "PIN (6 digits)", "PIN (6 цифр)", "PIN (6 лічбаў)", "PIN (6 сан)", "PIN (6 raqam)", "PIN (6 rəqəm)", "PIN (6 Ziffern)", "PIN (6 dígitos)", "PIN (6 chiffres)", "PIN (6 dígitos)", "PIN (6 hane)" } },
	{ "type_password", { "Пароль (буквы и цифры)", "Password (letters & digits)", "Пароль (літери й цифри)", "Пароль (літары і лічбы)", "Құпия сөз (әріптер мен сандар)", "Parol (harf va raqamlar)", "Şifrə (hərf və rəqəmlər)", "Passwort (Buchstaben & Ziffern)", "Contraseña (letras y números)", "Mot de passe (lettres et chiffres)", "Senha (letras e números)", "Parola (harf ve rakam)" } },
	{ "enter_passcode", { "Введите код-пароль", "Enter passcode", "Введіть код-пароль", "Увядзіце код-пароль", "Код-парольді енгізіңіз", "Kod-parolni kiriting", "Kodu daxil edin", "Passcode eingeben", "Introduce el código", "Entrez le code", "Digite o código", "Şifreyi girin" } },
	{ "enter_password", { "Введите пароль", "Enter password", "Введіть пароль", "Увядзіце пароль", "Құпия сөзді енгізіңіз", "Parolni kiriting", "Şifrəni daxil edin", "Passwort eingeben", "Introduce la contraseña", "Entrez le mot de passe", "Digite a senha", "Parolayı girin" } },
	{ "create_passcode", { "Придумайте код-пароль", "Create passcode", "Придумайте код-пароль", "Прыдумайце код-пароль", "Код-пароль ойлап табыңыз", "Kod-parol yarating", "Kod yaradın", "Passcode erstellen", "Crea un código", "Créer un code", "Criar código", "Şifre oluştur" } },
	{ "create_password", { "Придумайте пароль", "Create password", "Придумайте пароль", "Прыдумайце пароль", "Құпия сөз ойлап табыңыз", "Parol yarating", "Şifrə yaradın", "Passwort erstellen", "Crea una contraseña", "Créer un mot de passe", "Criar senha", "Parola oluştur" } },
	{ "repeat_passcode", { "Повторите код-пароль", "Re-enter passcode", "Повторіть код-пароль", "Паўтарыце код-пароль", "Код-парольді қайталаңыз", "Kod-parolni takrorlang", "Kodu təkrarlayın", "Passcode wiederholen", "Repite el código", "Répétez le code", "Repita o código", "Şifreyi tekrar girin" } },
	{ "wrong_passcode", { "Неверный код-пароль", "Wrong passcode", "Невірний код-пароль", "Няправільны код-пароль", "Қате код-пароль", "Noto'g'ri kod-parol", "Yanlış kod", "Falscher Passcode", "Código incorrecto", "Code incorrect", "Código incorreto", "Yanlış şifre" } },
	{ "mismatch_passcode", { "Коды не совпадают", "Passcodes don't match", "Коди не збігаються", "Коды не супадаюць", "Кодтар сәйкес келмейді", "Kodlar mos kelmadi", "Kodlar uyğun gəlmir", "Passcodes stimmen nicht überein", "Los códigos no coinciden", "Les codes ne correspondent pas", "Os códigos não coincidem", "Şifreler eşleşmiyor" } },
	{ "autolock_title", { "Автоблокировка", "Auto-lock", "Автоблокування", "Аўтаблакіроўка", "Автоқұлыптау", "Avtoqulflash", "Avtokilid", "Auto-Sperre", "Bloqueo automático", "Verrouillage auto", "Bloqueio automático", "Otomatik kilit" } },
	{ "autolock_immediate", { "Сразу при выходе", "Immediately on exit", "Одразу при виході", "Адразу пры выхадзе", "Шыққанда бірден", "Chiqishda darhol", "Çıxdıqda dərhal", "Sofort beim Verlassen", "Al salir", "Immédiatement", "Ao sair", "Çıkışta hemen" } },
	{ "autolock_1m", { "1 мин", "1 min", "1 хв", "1 хв", "1 мин", "1 daq", "1 dəq", "1 Min.", "1 min", "1 min", "1 min", "1 dk" } },
	{ "autolock_5m", { "5 мин", "5 min", "5 хв", "5 хв", "5 мин", "5 daq", "5 dəq", "5 Min.", "5 min", "5 min", "5 min", "5 dk" } },
	{ "autolock_15m", { "15 мин", "15 min", "15 хв", "15 хв", "15 мин", "15 daq", "15 dəq", "15 Min.", "15 min", "15 min", "15 min", "15 dk" } },
	{ "autolock_1h", { "1 час", "1 hour", "1 год", "1 гадз", "1 сағ", "1 soat", "1 saat", "1 Std.", "1 hora", "1 heure", "1 hora", "1 saat" } },
	{ "lock_on_bg", { "Блокировать при сворачивании окна", "Lock when window is minimized", "Блокувати при згортанні вікна", "Блакіраваць пры згортванні акна", "Терезе кішірейтілгенде құлыптау", "Oyna yig'ilganda qulflash", "Pəncərə kiçildildikdə kilidlə", "Beim Minimieren sperren", "Bloquear al minimizar", "Verrouiller à la réduction", "Bloquear ao minimizar", "Küçültüldüğünde kilitle" } },
	{ "change_passcode", { "Изменить код-пароль", "Change passcode", "Змінити код-пароль", "Змяніць код-пароль", "Код-парольді өзгерту", "Kod-parolni o'zgartirish", "Kodu dəyiş", "Passcode ändern", "Cambiar código", "Changer le code", "Alterar código", "Şifreyi değiştir" } },
	{ "set_passcode", { "Задать код-пароль", "Set passcode", "Задати код-пароль", "Задаць код-пароль", "Код-пароль орнату", "Kod-parol o'rnatish", "Kod təyin et", "Passcode festlegen", "Crear código", "Définir un code", "Definir código", "Şifre belirle" } },
	{ "lock_all_now", { "Заблокировать открытые чаты сейчас", "Lock unlocked chats now", "Заблокувати відкриті чати зараз", "Заблакіраваць адкрытыя чаты зараз", "Ашық чаттарды қазір құлыптау", "Ochiq chatlarni hozir qulflash", "Açıq çatları indi kilidlə", "Entsperrte Chats jetzt sperren", "Bloquear chats ahora", "Verrouiller maintenant", "Bloquear agora", "Sohbetleri şimdi kilitle" } },
	{ "disable_lock", { "Отключить блокировку чатов", "Disable chat lock", "Вимкнути блокування чатів", "Адключыць блакіроўку чатаў", "Чат құлпын өшіру", "Chat qulfini o'chirish", "Çat kilidini söndür", "Chat-Sperre deaktivieren", "Desactivar bloqueo", "Désactiver le verrouillage", "Desativar bloqueio", "Sohbet kilidini kapat" } },
	{ "header_title", { "Заголовок окна", "Window header title", "Заголовок вікна", "Загаловак акна", "Терезе тақырыбы", "Oyna sarlavhasi", "Pəncərə başlığı", "Fenstertitel", "Título de ventana", "Titre de la fenêtre", "Título da janela", "Pencere başlığı" } },
	{ "boost_network", { "Ускорение загрузок и сети", "Boost downloads & network", "Прискорення завантажень і мережі", "Паскарэнне загрузак і сеткі", "Жүктеу мен желіні жылдамдату", "Yuklash va tarmoqni tezlashtirish", "Yükləmə və şəbəkə sürətləndirmə", "Downloads & Netzwerk beschleunigen", "Acelerar descargas y red", "Accélérer téléchargements", "Acelerar downloads e rede", "İndirme ve ağı hızlandır" } },
	{ "collapse_voice", { "Сворачивать расшифровку ГС по умолчанию", "Collapse voice transcripts by default", "Згортати розшифровку ГП за замовчуванням", "Згортваць расшыфроўку ГП па змаўчанні", "Дауыстық мәтінді әдепкіде жинау", "Ovozli matnni sukut bo'yicha yig'ish", "Səsli mətni standart olaraq yığ", "Sprachtranskripte standardmäßig einklappen", "Contraer transcripciones por defecto", "Réduire les transcriptions par défaut", "Recolher transcrições por padrão", "Sesli metinleri varsayılan daralt" } },
	{ "hub_ghost", { "Призрак", "Ghost Mode", "Привид", "Прывід", "Елес режимі", "Arvoh rejimi", "Kabus rejimi", "Geistermodus", "Modo fantasma", "Mode fantôme", "Modo fantasma", "Hayalet modu" } },
	{ "hub_spy", { "Шпион", "Spy Mode", "Шпигун", "Шпіён", "Тыңшы", "Josus rejimi", "Casus rejimi", "Spionagemodus", "Modo espía", "Mode espion", "Modo espião", "Casus modu" } },
	{ "hub_custom", { "Кастом", "Appearance", "Кастом", "Кастам", "Көркемдеу", "Ko'rinish", "Görünüş", "Design", "Apariencia", "Apparence", "Aparência", "Görünüm" } },
	{ "hub_chats", { "Чаты", "Chats", "Чати", "Чаты", "Чаттар", "Chatlar", "Çatlar", "Chats", "Chats", "Discussions", "Conversas", "Sohbetler" } },
	{ "hub_plugins", { "Плагины (Python)", "Plugins (Python)", "Плагіни (Python)", "Плагіны (Python)", "Плагиндер (Python)", "Plaginlar (Python)", "Plaginlər (Python)", "Plugins (Python)", "Plugins (Python)", "Plugins (Python)", "Plugins (Python)", "Eklentiler (Python)" } },
	{ "hub_proxy", { "Прокси и прочее", "Proxy & Other", "Проксі та інше", "Проксі і іншае", "Прокси және т.б.", "Proksi va boshqalar", "Proksi və digər", "Proxy & Sonstiges", "Proxy y otros", "Proxy et autres", "Proxy e outros", "Proxy ve diğer" } },
};

} // namespace

QString I18n(QStringView key) {
	const auto idx = ActiveLangIndex();
	const auto utf8 = key.toUtf8();
	for (const auto &e : kI18nTable) {
		if (utf8 == e.key) {
			return QString::fromUtf8(e.v[idx]);
		}
	}
	return key.toString();
}

QString Tr(QStringView ru, QStringView en) {
	const auto idx = ActiveLangIndex();
	if (idx == 0) {
		return ru.toString();
	}
	if (idx >= 2 && idx <= 11) {
		const auto enUtf8 = en.toUtf8();
		const auto *beginPtr = std::begin(details::kTrLocalizedTable);
		const auto *endPtr = std::end(details::kTrLocalizedTable);
		const auto *it = std::lower_bound(
			beginPtr,
			endPtr,
			enUtf8.constData(),
			[](const details::TrLocalizedRow &row, const char *target) {
				return std::strcmp(row.en, target) < 0;
			});
		if (it != endPtr && std::strcmp(it->en, enUtf8.constData()) == 0) {
			const auto *translated = it->langs[idx - 2];
			if (translated && translated[0] != '\0') {
				return QString::fromUtf8(translated);
			}
		}
		const auto ruUtf8 = ru.toUtf8();
		for (const auto &e : kI18nTable) {
			if (ruUtf8 == e.v[0] || enUtf8 == e.v[1]) {
				return QString::fromUtf8(e.v[idx]);
			}
		}
	}
	return en.toString();
}

QString GenerateRandomSecret() {
	auto bytes = std::array<uint8_t, 16>();
	base::RandomFill(bytes.data(), bytes.size());
	return QString::fromLatin1(QByteArray(reinterpret_cast<const char*>(bytes.data()), int(bytes.size())).toHex().toLower());
}

bool IsValidHexSecret(const QString &secret) {
	if (secret.size() != 32) {
		return false;
	}
	for (const auto &ch : secret) {
		const auto c = ch.unicode();
		const auto isHex = (c >= '0' && c <= '9')
			|| (c >= 'a' && c <= 'f')
			|| (c >= 'A' && c <= 'F');
		if (!isHex) {
			return false;
		}
	}
	const auto lower = secret.toLower();
	return (lower != u"00000000000000000000000000000000"_q)
		&& (lower != u"00000000000000000000000000000001"_q);
}

bool IsValidWsProxyCustomDomain(const QString &raw) {
	const auto domain = raw.trimmed().toLower();
	if (domain.isEmpty()) {
		return true;
	}
	if (domain.size() > 253) {
		return false;
	}
	if (domain.contains('/') || domain.contains(':') || domain.contains('@')
		|| domain.contains('?') || domain.contains('#') || domain.contains('\\')
		|| domain.contains('[') || domain.contains(']')
		|| domain.contains(u".."_q)
		|| domain.startsWith('.') || domain.endsWith('.')
		|| domain.startsWith('-') || domain.endsWith('-')) {
		return false;
	}
	for (const auto &ch : domain) {
		if (ch.isSpace()) {
			return false;
		}
	}
	if (domain == u"localhost"_q
		|| domain.endsWith(u".localhost"_q)
		|| domain.endsWith(u".local"_q)
		|| domain.endsWith(u".internal"_q)) {
		return false;
	}
	QHostAddress ip;
	if (ip.setAddress(domain)) {
		return false;
	}
	const auto labels = domain.split('.');
	if (labels.size() < 2) {
		return false;
	}
	static const QRegularExpression kLabelRx(u"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$"_q);
	static const QRegularExpression kNumericLabelRx(u"^(?:0x[0-9a-f]+|[0-9]+)$"_q);
	static const QRegularExpression kTldRx(u"^[a-z]{2,63}$"_q);
	auto allNumeric = true;
	for (const auto &label : labels) {
		if (label.isEmpty() || label.size() > 63 || !kLabelRx.match(label).hasMatch()) {
			return false;
		}
		if (!kNumericLabelRx.match(label).hasMatch()) {
			allNumeric = false;
		}
	}
	if (allNumeric) {
		return false;
	}
	return kTldRx.match(labels.back()).hasMatch();
}

QString M3VariantToString(int variant) {
	switch (variant) {
	case 1: return QString::fromLatin1("expressive");
	case 2: return QString::fromLatin1("fruit_salad");
	case 3: return QString::fromLatin1("vibrant");
	case 4: return QString::fromLatin1("neutral");
	case 5: return QString::fromLatin1("monochrome");
	case 6: return QString::fromLatin1("rainbow");
	case 7: return QString::fromLatin1("fidelity");
	case 8: return QString::fromLatin1("content");
	case 9: return QString::fromLatin1("oled");
	case 0:
	default: return QString::fromLatin1("tonal_spot");
	}
}

int M3VariantFromString(const QString &str) {
	const auto s = str.trimmed().toLower();
	if (s == "expressive") return 1;
	if (s == "fruit_salad" || s == "fruitsalad") return 2;
	if (s == "vibrant") return 3;
	if (s == "neutral" || s == "spritz") return 4;
	if (s == "monochrome") return 5;
	if (s == "rainbow") return 6;
	if (s == "fidelity") return 7;
	if (s == "content") return 8;
	if (s == "oled" || s == "amoled") return 9;
	return 0; // tonal_spot
}

QString M3VariantTitle(int variant, bool isRu) {
	switch (variant) {
	case 0: return u"Tonal Spot"_q;
	case 1: return u"Expressive"_q;
	case 2: return u"Fruit Salad"_q;
	case 3: return u"Vibrant"_q;
	case 4: return u"Neutral (Spritz)"_q;
	case 5: return u"Monochrome"_q;
	case 6: return u"Rainbow"_q;
	case 7: return u"Fidelity"_q;
	case 8: return u"Content"_q;
	case 9: return u"OLED (AMOLED)"_q;
	default: return u"Tonal Spot"_q;
	}
}

void LoadConfig() {
	loaded = true;
	QFile file(ConfigFilePath());
	if (!file.open(QIODevice::ReadOnly)) {
		return;
	}
	const auto data = file.readAll();
	file.close();
	const auto doc = QJsonDocument::fromJson(data);
	if (!doc.isObject()) {
		// Keep the broken file for diagnostics instead of silently overwriting
		// it with defaults on the next SaveConfig().
		const auto backup = ConfigFilePath() + u".corrupt"_q;
		QFile::remove(backup);
		QFile::rename(ConfigFilePath(), backup);
		return;
	}
	const auto root = doc.object();
	auto &cfg = globalConfig;
	initialSetupDone = root["initialSetupDone"].toBool();

	if (root.contains("antiDelete")) cfg.antiDelete = root["antiDelete"].toBool();
	if (root.contains("antiDeleteMark")) cfg.antiDeleteMark = static_cast<AntiDeleteMark>(root["antiDeleteMark"].toInt());
	if (root.contains("antiDeleteCustomMark")) cfg.antiDeleteCustomMark = root["antiDeleteCustomMark"].toString();
	if (root.contains("antiDeleteMarkColor")) cfg.antiDeleteMarkColor = static_cast<uint32>(root["antiDeleteMarkColor"].toDouble());
	if (root.contains("saveMessageRevisions")) cfg.saveMessageRevisions = root["saveMessageRevisions"].toBool();
	if (root.contains("spyAutoCleanDays")) cfg.spyAutoCleanDays = std::max(0, root["spyAutoCleanDays"].toInt());
	if (root.contains("bypassProtection")) cfg.bypassProtection = root["bypassProtection"].toBool();
	if (root.contains("deletedMessagesHidden")) cfg.deletedMessagesHidden = root["deletedMessagesHidden"].toBool();
	if (root.contains("blurMediaBackground")) cfg.blurMediaBackground = root["blurMediaBackground"].toBool();

	if (root.contains("ghostMode")) cfg.ghostMode = root["ghostMode"].toBool();
	if (root.contains("dontReadMessages")) cfg.dontReadMessages = root["dontReadMessages"].toBool();
	if (root.contains("dontReadStories")) cfg.dontReadStories = root["dontReadStories"].toBool();
	if (root.contains("dontSendOnline")) cfg.dontSendOnline = root["dontSendOnline"].toBool();
	if (root.contains("dontSendTyping")) cfg.dontSendTyping = root["dontSendTyping"].toBool();
	if (root.contains("hideTyping")) cfg.hideTyping = root["hideTyping"].toBool();
	if (root.contains("goOfflineAutomatically")) cfg.goOfflineAutomatically = root["goOfflineAutomatically"].toBool();
	if (root.contains("storyGhostAlert")) cfg.storyGhostAlert = root["storyGhostAlert"].toBool();

	if (root.contains("localPremium")) cfg.localPremium = root["localPremium"].toBool();
	if (root.contains("disableAds")) cfg.disableAds = root["disableAds"].toBool();
	if (root.contains("localColorIndex")) cfg.localColorIndex = root["localColorIndex"].toInt();
	if (root.contains("localBackgroundEmojiId")) cfg.localBackgroundEmojiId = uint64(root["localBackgroundEmojiId"].toVariant().toLongLong());
	if (root.contains("localProfileColorIndex")) cfg.localProfileColorIndex = root["localProfileColorIndex"].toInt();
	if (root.contains("localProfileBackgroundEmojiId")) cfg.localProfileBackgroundEmojiId = uint64(root["localProfileBackgroundEmojiId"].toVariant().toLongLong());
	if (root.contains("localEmojiStatusId")) cfg.localEmojiStatusId = uint64(root["localEmojiStatusId"].toVariant().toLongLong());

	if (root.contains("avatarShape")) cfg.avatarShape = static_cast<AvatarShape>(root["avatarShape"].toInt());
	if (root.contains("avatarCornerRadius")) cfg.avatarCornerRadius = root["avatarCornerRadius"].toInt();
	if (root.contains("singleCornerRadius")) cfg.singleCornerRadius = root["singleCornerRadius"].toBool();
	if (root.contains("disableCustomBackgrounds")) cfg.disableCustomBackgrounds = root["disableCustomBackgrounds"].toBool();
	if (root.contains("hidePremiumStatuses")) cfg.hidePremiumStatuses = root["hidePremiumStatuses"].toBool();
	if (root.contains("monospaceFont")) {
		cfg.monospaceFont = root["monospaceFont"].toString();
		if (!cfg.monospaceFont.isEmpty()) {
			style::SetCustomMonospaceFont(cfg.monospaceFont);
		}
	}
	if (root.contains("hideAllChatsTab")) cfg.hideAllChatsTab = root["hideAllChatsTab"].toBool();
	if (root.contains("trayGhostMode")) cfg.trayGhostMode = root["trayGhostMode"].toBool();
	if (root.contains("monochromeTrayIcon")) Core::App().settings().setTrayIconMonochrome(root["monochromeTrayIcon"].toBool());
	if (root.contains("trayStreamerMode")) cfg.trayStreamerMode = root["trayStreamerMode"].toBool();
	if (root.contains("streamerModeActive")) cfg.streamerModeActive = root["streamerModeActive"].toBool();
	if (root.contains("drawerMyProfile")) cfg.drawerMyProfile = root["drawerMyProfile"].toBool();
	if (root.contains("drawerNewGroup")) cfg.drawerNewGroup = root["drawerNewGroup"].toBool();
	if (root.contains("drawerNewChannel")) cfg.drawerNewChannel = root["drawerNewChannel"].toBool();
	if (root.contains("drawerContacts")) cfg.drawerContacts = root["drawerContacts"].toBool();
	if (root.contains("drawerCalls")) cfg.drawerCalls = root["drawerCalls"].toBool();
	if (root.contains("drawerSavedMessages")) cfg.drawerSavedMessages = root["drawerSavedMessages"].toBool();
	if (root.contains("drawerNightMode")) cfg.drawerNightMode = root["drawerNightMode"].toBool();
	if (root.contains("drawerGhostMode")) cfg.drawerGhostMode = root["drawerGhostMode"].toBool();
	if (root.contains("drawerStreamerMode")) cfg.drawerStreamerMode = root["drawerStreamerMode"].toBool();

	if (root.contains("showOnlyAddedStickers")) cfg.showOnlyAddedStickers = root["showOnlyAddedStickers"].toBool();
	if (root.contains("unlimitedRecentStickers")) cfg.unlimitedRecentStickers = root["unlimitedRecentStickers"].toBool();
	if (root.contains("hideReactionsBar")) cfg.hideReactionsBar = root["hideReactionsBar"].toBool();
	if (root.contains("hideReactionsUnderMessage")) cfg.hideReactionsUnderMessage = root["hideReactionsUnderMessage"].toBool();
	if (root.contains("hideReactionsAnimations")) cfg.hideReactionsAnimations = root["hideReactionsAnimations"].toBool();
	if (root.contains("channelBottomAction")) cfg.channelBottomAction = static_cast<ChannelBottomAction>(root["channelBottomAction"].toInt());
	if (root.contains("quickAdminShortcuts")) cfg.quickAdminShortcuts = root["quickAdminShortcuts"].toBool();
	if (root.contains("disableGreetingSticker")) cfg.disableGreetingSticker = root["disableGreetingSticker"].toBool();
	if (root.contains("menuMessageShot")) cfg.menuMessageShot = static_cast<ContextMenuDisplay>(root["menuMessageShot"].toInt());
	if (root.contains("replaceWithIcons")) cfg.replaceWithIcons = root["replaceWithIcons"].toBool();
	if (root.contains("removeMessageTail")) cfg.removeMessageTail = root["removeMessageTail"].toBool();
	if (root.contains("hideSideShareButton")) cfg.hideSideShareButton = root["hideSideShareButton"].toBool();
	if (root.contains("disableColorfulReplies")) cfg.disableColorfulReplies = root["disableColorfulReplies"].toBool();
	if (root.contains("translucentDeletedMessages")) cfg.translucentDeletedMessages = root["translucentDeletedMessages"].toBool();
	if (root.contains("autoRevealSpoilers")) cfg.autoRevealSpoilers = root["autoRevealSpoilers"].toBool();
	if (root.contains("unlimitedPinnedChats")) cfg.unlimitedPinnedChats = root["unlimitedPinnedChats"].toBool(true);
	if (root.contains("dmStreaksEnabled")) cfg.dmStreaksEnabled = root["dmStreaksEnabled"].toBool(true);
	if (root.contains("videoLoopEnabled")) cfg.videoLoopEnabled = root["videoLoopEnabled"].toBool(false);
	if (root.contains("messageBubbleRadius")) cfg.messageBubbleRadius = root["messageBubbleRadius"].toInt();
	if (root.contains("menuReactions")) cfg.menuReactions = static_cast<ContextMenuDisplay>(root["menuReactions"].toInt());
	if (root.contains("menuViews")) cfg.menuViews = static_cast<ContextMenuDisplay>(root["menuViews"].toInt());
	if (root.contains("menuHideLocally")) cfg.menuHideLocally = static_cast<ContextMenuDisplay>(root["menuHideLocally"].toInt());
	if (root.contains("menuUserMessages")) cfg.menuUserMessages = static_cast<ContextMenuDisplay>(root["menuUserMessages"].toInt());
	if (root.contains("menuDetails")) cfg.menuDetails = static_cast<ContextMenuDisplay>(root["menuDetails"].toInt());
	if (root.contains("menuRepeat")) cfg.menuRepeat = static_cast<ContextMenuDisplay>(root["menuRepeat"].toInt());
	if (root.contains("showAttachButton")) cfg.showAttachButton = root["showAttachButton"].toBool();
	if (root.contains("showCommandsButton")) cfg.showCommandsButton = root["showCommandsButton"].toBool();
	if (root.contains("showTtlButton")) cfg.showTtlButton = root["showTtlButton"].toBool();
	if (root.contains("showEmojiButton")) cfg.showEmojiButton = root["showEmojiButton"].toBool();
	if (root.contains("showVoiceButton")) cfg.showVoiceButton = root["showVoiceButton"].toBool();
	if (root.contains("showGiftButton")) cfg.showGiftButton = root["showGiftButton"].toBool();
	if (root.contains("uiSounds")) cfg.uiSounds = root["uiSounds"].toBool();
	if (root.contains("dynamicVoiceMorph")) cfg.dynamicVoiceMorph = root["dynamicVoiceMorph"].toBool();
	if (root.contains("typingAnimation")) cfg.typingAnimation = root["typingAnimation"].toBool();
	if (root.contains("animTouRipples")) cfg.animTouRipples = root["animTouRipples"].toBool();
	if (root.contains("smoothInertialScroll")) cfg.smoothInertialScroll = root["smoothInertialScroll"].toBool(false);
	if (root.contains("animSlidingPill")) cfg.animSlidingPill = root["animSlidingPill"].toBool(true);
	if (root.contains("animSpringMessages")) cfg.animSpringMessages = root["animSpringMessages"].toBool(true);
	if (root.contains("animReactionBounce")) cfg.animReactionBounce = root["animReactionBounce"].toBool(true);
	if (root.contains("animSoftReveal")) cfg.animSoftReveal = root["animSoftReveal"].toBool(true);
	if (root.contains("animChatTransitions")) cfg.animChatTransitions = root["animChatTransitions"].toBool(true);
	if (root.contains("openAttachOnHover")) cfg.openAttachOnHover = root["openAttachOnHover"].toBool();
	if (root.contains("openEmojiOnHover")) cfg.openEmojiOnHover = root["openEmojiOnHover"].toBool();

	// Webview
	if (root.contains("spoofWebviewAsAndroid")) cfg.spoofWebviewAsAndroid = root["spoofWebviewAsAndroid"].toBool();
	if (root.contains("increaseWebviewHeight")) cfg.increaseWebviewHeight = root["increaseWebviewHeight"].toBool();
	if (root.contains("increaseWebviewWidth")) cfg.increaseWebviewWidth = root["increaseWebviewWidth"].toBool();

	// Ghost Extensions
	if (root.contains("markReadAfterAction")) cfg.markReadAfterAction = root["markReadAfterAction"].toBool();

	// Profile & UI
	if (root.contains("showPeerId")) cfg.showPeerId = root["showPeerId"].toBool();

	// Confirmations & Extras
	if (root.contains("stickerConfirmation")) cfg.stickerConfirmation = root["stickerConfirmation"].toBool();
	if (root.contains("voiceConfirmation")) cfg.voiceConfirmation = root["voiceConfirmation"].toBool();
	if (root.contains("roundConfirmation")) cfg.roundConfirmation = root["roundConfirmation"].toBool();
	if (root.contains("confirmCalls")) cfg.confirmCalls = root["confirmCalls"].toBool();
	if (root.contains("timeWithSeconds")) cfg.timeWithSeconds = root["timeWithSeconds"].toBool();
	if (root.contains("alwaysSendHdPhotos")) cfg.alwaysSendHdPhotos = root["alwaysSendHdPhotos"].toBool();
	if (root.contains("showOnlineStatusInDialogs")) cfg.showOnlineStatusInDialogs = root["showOnlineStatusInDialogs"].toBool();

	// Link Guard
	if (root.contains("linkGuardCheckEnabled")) cfg.linkGuardCheckEnabled = root["linkGuardCheckEnabled"].toBool();
	if (root.contains("linkGuardShowMode")) cfg.linkGuardShowMode = root["linkGuardShowMode"].toInt();
	if (root.contains("linkGuardExpandShort")) cfg.linkGuardExpandShort = root["linkGuardExpandShort"].toBool();
	if (root.contains("linkGuardCheckAge")) cfg.linkGuardCheckAge = root["linkGuardCheckAge"].toBool();
	if (root.contains("linkGuardCleanOnOpen")) cfg.linkGuardCleanOnOpen = root["linkGuardCleanOnOpen"].toBool();
	if (root.contains("linkGuardCleanOutgoing")) cfg.linkGuardCleanOutgoing = root["linkGuardCleanOutgoing"].toBool();
	if (root.contains("linkGuardAggressive")) cfg.linkGuardAggressive = root["linkGuardAggressive"].toBool();
	if (root.contains("linkGuardUseDatabase")) cfg.linkGuardUseDatabase = root["linkGuardUseDatabase"].toBool();
	if (root.contains("linkGuardWhitelist")) {
		cfg.linkGuardWhitelist.clear();
		for (const auto &val : root["linkGuardWhitelist"].toArray()) {
			if (int(cfg.linkGuardWhitelist.size()) >= kMaxWhitelistEntries) {
				break;
			}
			const auto dom = val.toString().trimmed().toLower();
			if (!dom.isEmpty() && dom.size() <= 253) {
				cfg.linkGuardWhitelist.push_back(dom);
			}
		}
	}
	if (root.contains("linkGuardStatsCleaned")) cfg.linkGuardStatsCleaned = static_cast<int64>(root["linkGuardStatsCleaned"].toDouble());
	if (root.contains("linkGuardStatsWarned")) cfg.linkGuardStatsWarned = static_cast<int64>(root["linkGuardStatsWarned"].toDouble());
	if (root.contains("linkGuardDbBuilt")) cfg.linkGuardDbBuilt = root["linkGuardDbBuilt"].toString();
	if (root.contains("linkGuardDbEntries")) cfg.linkGuardDbEntries = root["linkGuardDbEntries"].toInt();
	if (root.contains("linkGuardDbCheckedAt")) cfg.linkGuardDbCheckedAt = static_cast<uint64>(root["linkGuardDbCheckedAt"].toDouble());

	if (root.contains("m3SeedColor")) cfg.m3SeedColor = static_cast<uint32>(root["m3SeedColor"].toDouble());
	if (root.contains("m3ColorSchemeVariant")) {
		const auto val = root["m3ColorSchemeVariant"];
		if (val.isString()) {
			cfg.m3ColorSchemeVariant = M3VariantFromString(val.toString());
		} else {
			cfg.m3ColorSchemeVariant = val.toInt();
		}
	} else if (root.contains("m3SchemeVariant")) {
		cfg.m3ColorSchemeVariant = root["m3SchemeVariant"].toInt();
	}
	if (root.contains("m3ContrastLevel")) cfg.m3ContrastLevel = root["m3ContrastLevel"].toDouble();
	if (root.contains("classicTelegramSettings")) cfg.classicTelegramSettings = root["classicTelegramSettings"].toBool();
	if (root.contains("materialChatList")) cfg.materialChatList = root["materialChatList"].toBool();
	if (root.contains("materialChats")) cfg.materialChats = root["materialChats"].toBool();
	if (root.contains("hideVoiceTranscriptionInDialogs")) cfg.hideVoiceTranscriptionInDialogs = root["hideVoiceTranscriptionInDialogs"].toBool();
	if (root.contains("collapseVoiceTranscripts")) cfg.collapseVoiceTranscripts = root["collapseVoiceTranscripts"].toBool(true);
	if (root.contains("boostNetworkSpeed")) cfg.boostNetworkSpeed = root["boostNetworkSpeed"].toBool(true);
	if (root.contains("dialogsHeaderTitleMode")) cfg.dialogsHeaderTitleMode = std::clamp(root["dialogsHeaderTitleMode"].toInt(1), 0, 4);
	if (root.contains("dialogsHeaderCustomTitle")) cfg.dialogsHeaderCustomTitle = root["dialogsHeaderCustomTitle"].toString();
	if (root.contains("chatMenuShowDeleted")) cfg.chatMenuShowDeleted = root["chatMenuShowDeleted"].toBool(true);
	if (root.contains("chatMenuShowLock")) cfg.chatMenuShowLock = root["chatMenuShowLock"].toBool(true);
	if (root.contains("chatLockPinHash")) cfg.chatLockPinHash = root["chatLockPinHash"].toString();
	if (root.contains("chatLockPinSalt")) cfg.chatLockPinSalt = root["chatLockPinSalt"].toString();
	if (root.contains("chatLockType")) cfg.chatLockType = std::clamp(root["chatLockType"].toInt(0), 0, 2);
	if (root.contains("chatLockOnBackground")) cfg.chatLockOnBackground = root["chatLockOnBackground"].toBool(true);
	if (root.contains("chatLockAutoLockMs")) cfg.chatLockAutoLockMs = static_cast<int64>(root["chatLockAutoLockMs"].toDouble(300000));
	cfg.lockedChatIds.clear();
	if (root.contains("lockedChatIds")) {
		for (const auto &v : root["lockedChatIds"].toArray()) {
			bool ok = false;
			const auto id = v.toString().toULongLong(&ok);
			if (ok && id != 0) {
				cfg.lockedChatIds.insert(id);
			}
		}
	}
	if (root.contains("materialProfile")) cfg.materialProfile = root["materialProfile"].toBool();
	if (root.contains("materialSidebar")) cfg.materialSidebar = root["materialSidebar"].toBool();
	if (root.contains("materialQrCode")) cfg.materialQrCode = root["materialQrCode"].toBool();
	if (root.contains("materialPalette")) cfg.materialPalette = root["materialPalette"].toBool();
	if (root.contains("chatBgMode")) cfg.chatBgMode = std::clamp(root["chatBgMode"].toInt(0), 0, 8);
	if (root.contains("chatBgImagePath")) cfg.chatBgImagePath = root["chatBgImagePath"].toString();
	if (cfg.chatBgMode == 8 && (cfg.chatBgImagePath.isEmpty() || !QFile::exists(cfg.chatBgImagePath))) {
		cfg.chatBgMode = 0;
	}
	if (root.contains("snowInDialogs")) cfg.snowInDialogs = root["snowInDialogs"].toBool();
	if (root.contains("snowInChat")) cfg.snowInChat = root["snowInChat"].toBool();
	if (root.contains("snowParticleStyle")) cfg.snowParticleStyle = std::clamp(root["snowParticleStyle"].toInt(), 0, 4);
	if (root.contains("autoCheckUpdates")) cfg.autoCheckUpdates = root["autoCheckUpdates"].toBool();
	if (root.contains("ignoredUpdateTag")) cfg.ignoredUpdateTag = root["ignoredUpdateTag"].toString();
	if (root.contains("snoozedUpdateTag")) cfg.snoozedUpdateTag = root["snoozedUpdateTag"].toString();
	if (root.contains("snoozeUpdateLaunches")) {
		cfg.snoozeUpdateLaunches = std::clamp(root["snoozeUpdateLaunches"].toInt(0), 0, 100);
	}
	if (root.contains("installedUpdateTag")) cfg.installedUpdateTag = root["installedUpdateTag"].toString();
	if (root.contains("installedAssetSha256")) cfg.installedAssetSha256 = root["installedAssetSha256"].toString().trimmed().toLower();

	if (root.contains("pixelgramBadgeEnabled")) cfg.pixelgramBadgeEnabled = root["pixelgramBadgeEnabled"].toBool(true);
	if (root.contains("pixelgramBadgeStyle")) {
		const auto st = root["pixelgramBadgeStyle"].toString().trimmed().toLower();
		if (st == u"cherry"_q || st == u"accent"_q || st == u"mono"_q || st == u"donor"_q || st == u"dev"_q) {
			cfg.pixelgramBadgeStyle = st;
		}
	}
	if (root.contains("profileBannerType")) {
		const auto bt = root["profileBannerType"].toString().trimmed().toLower();
		if (bt == u"none"_q || bt == u"solid"_q || bt == u"pattern"_q || bt == u"image"_q || bt == u"gif"_q || bt == u"mp4"_q) {
			cfg.profileBannerType = bt;
		}
	}
	if (root.contains("profileBannerColor")) cfg.profileBannerColor = static_cast<uint32>(root["profileBannerColor"].toDouble());
	if (root.contains("profileBannerColor2")) cfg.profileBannerColor2 = static_cast<uint32>(root["profileBannerColor2"].toDouble());
	if (root.contains("profileBannerPattern")) {
		const auto pat = root["profileBannerPattern"].toString().trimmed().toLower();
		if (pat == u"none"_q || pat == u"grid"_q || pat == u"dots"_q || pat == u"diagonal"_q || pat == u"waves"_q || pat == u"circles"_q || pat == u"gradient"_q
			|| IsFreeAnimatedBannerPattern(pat) || IsDevBannerPattern(pat) || IsDonorBannerPattern(pat)) {
			cfg.profileBannerPattern = pat;
		}
	}
	if (root.contains("profileBannerLocalPath")) cfg.profileBannerLocalPath = root["profileBannerLocalPath"].toString();
	if (root.contains("profileBannerUpdatedAt")) cfg.profileBannerUpdatedAt = static_cast<int64>(root["profileBannerUpdatedAt"].toDouble());
	if ((cfg.profileBannerType == u"image"_q || cfg.profileBannerType == u"gif"_q || cfg.profileBannerType == u"mp4"_q)
		&& (cfg.profileBannerLocalPath.isEmpty() || !QFile::exists(cfg.profileBannerLocalPath))) {
		cfg.profileBannerType = u"none"_q;
	}
	if (root.contains("firebaseRefreshToken")) cfg.firebaseRefreshToken = root["firebaseRefreshToken"].toString();
	if (root.contains("firebaseUid")) cfg.firebaseUid = root["firebaseUid"].toString();

	if (root.contains("wsProxyEnabled")) cfg.wsProxyEnabled = root["wsProxyEnabled"].toBool();
	if (root.contains("wsProxyDisableTls")) cfg.wsProxyDisableTls = root["wsProxyDisableTls"].toBool();
	if (root.contains("wsProxyCustomDomain")) {
		const auto dom = root["wsProxyCustomDomain"].toString().trimmed().toLower();
		if (IsValidWsProxyCustomDomain(dom)) {
			cfg.wsProxyCustomDomain = dom;
		}
	}
	if (root.contains("wsProxyConnectTimeoutMs")) {
		cfg.wsProxyConnectTimeoutMs = std::clamp(root["wsProxyConnectTimeoutMs"].toInt(6000), 2000, 30000);
	}
	if (root.contains("wsProxyPort")) {
		const auto p = root["wsProxyPort"].toInt();
		cfg.wsProxyPort = (p == 443 || p <= 0 || p > 65535) ? 1443 : p;
	}
	if (root.contains("wsProxySecret")) {
		cfg.wsProxySecret = root["wsProxySecret"].toString().trimmed().toLower();
	}
	if (root.contains("autoReplyEnabled")) {
		cfg.autoReplyEnabled = root["autoReplyEnabled"].toBool(false);
	}
	if (root.contains("autoReplyCooldownMinutes")) {
		cfg.autoReplyCooldownMinutes = std::clamp(root["autoReplyCooldownMinutes"].toInt(10), 0, 1440);
	}
	if (root.contains("autoReplyDelaySeconds")) {
		cfg.autoReplyDelaySeconds = std::clamp(root["autoReplyDelaySeconds"].toInt(2), 0, 60);
	}
	if (root.contains("autoReplyIgnoreBots")) {
		cfg.autoReplyIgnoreBots = root["autoReplyIgnoreBots"].toBool(true);
	}
	if (root.contains("autoReplyIgnoreMuted")) {
		cfg.autoReplyIgnoreMuted = root["autoReplyIgnoreMuted"].toBool(false);
	}
	if (root.contains("autoReplyQuoteMessage")) {
		cfg.autoReplyQuoteMessage = root["autoReplyQuoteMessage"].toBool(true);
	}
	if (root.contains("autoReplyRules") && root["autoReplyRules"].isArray()) {
		cfg.autoReplyRules.clear();
		const auto arr = root["autoReplyRules"].toArray();
		for (const auto &v : arr) {
			if (!v.isObject()) continue;
			const auto o = v.toObject();
			Config::AutoReplyRule r;
			r.id = o["id"].toString().trimmed();
			if (r.id.isEmpty()) {
				r.id = QString::number(QDateTime::currentMSecsSinceEpoch())
					+ u"_"_q
					+ QString::number(cfg.autoReplyRules.size());
			}
			r.enabled = o["enabled"].toBool(true);
			r.name = o["name"].toString();
			r.replyText = o["replyText"].toString();
			r.scheduleEnabled = o["scheduleEnabled"].toBool(false);
			r.startMinute = std::clamp(o["startMinute"].toInt(23 * 60), 0, 1439);
			r.endMinute = std::clamp(o["endMinute"].toInt(8 * 60), 0, 1439);
			r.daysMask = o["daysMask"].toInt(127) & 127;
			if (r.daysMask == 0) r.daysMask = 127;
			r.userMode = std::clamp(o["userMode"].toInt(0), 0, 2);
			r.users = o["users"].toString();
			r.matchMode = std::clamp(o["matchMode"].toInt(0), 0, 2);
			r.keywords = o["keywords"].toString();
			cfg.autoReplyRules.push_back(std::move(r));
		}
	}
	liteMode = root["liteMode"].toBool();
	if (!IsValidHexSecret(cfg.wsProxySecret)) {
		cfg.wsProxySecret = GenerateRandomSecret();
		SaveConfig();
	}

	if (!cfg.monospaceFont.isEmpty()) {
		style::SetCustomMonospaceFont(cfg.monospaceFont);
	}
	Ui::Text::SetAutoRevealSpoilers(cfg.autoRevealSpoilers);
}

void CheckGoOffline(not_null<Main::Session*> session) {
	if (!CurrentConfig().goOfflineAutomatically) {
		return;
	}
	session->api().request(MTPaccount_UpdateStatus(
		MTP_bool(true) // offline = true
	)).send();
}

bool MaybeShowStoryGhostAlert(
		not_null<Window::SessionController*> controller,
		Fn<void()> callback) {
	if (!CurrentConfig().storyGhostAlert || CurrentConfig().dontReadStories) {
		return false;
	}
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);
		box->setTitle(rpl::single(Tr(u"Предупреждение"_q, u"Warning"_q)));
		box->addRow(object_ptr<Ui::FlatLabel>(
			box,
			rpl::single(Tr(
				u"Невидимка для историй сейчас выключена.\n\n"
				"Автор увидит ваш просмотр. Включить невидимку перед открытием?"_q,
				u"Story Ghost Mode is currently disabled.\n\n"
				"The author will see that you viewed this story. Enable Ghost Mode before opening?"_q)),
			st::boxLabel),
			st::boxRowPadding + style::margins(0, 0, 0, st::boxLittleSkip));

		box->addButton(rpl::single(Tr(u"Включить"_q, u"Enable"_q)), [=] {
			CurrentConfig().dontReadStories = true;
			SaveConfig();
			box->closeBox();
			callback();
		});

		box->addButton(rpl::single(Tr(u"Открыть так"_q, u"Open anyway"_q)), [=] {
			CurrentConfig().storyGhostAlert = false;
			SaveConfig();
			box->closeBox();
			callback();
		});

		box->addLeftButton(tr::lng_cancel(), [=] {
			box->closeBox();
		});
	}));
	return true;
}

bool AreDeletedMessagesHidden() {
	return CurrentConfig().deletedMessagesHidden;
}

void SetDeletedMessagesHidden(bool hidden) {
	if (CurrentConfig().deletedMessagesHidden == hidden) {
		return;
	}
	CurrentConfig().deletedMessagesHidden = hidden;
	SaveConfig();
}

void ToggleDeletedMessagesHidden(Window::SessionController *controller) {
	SetDeletedMessagesHidden(!AreDeletedMessagesHidden());
	if (controller) {
		auto &owner = controller->session().data();
		const auto history = controller->activeChatCurrent().history();
		const auto migrated = history ? history->migrateFrom() : nullptr;
		for (const auto h : { history, migrated }) {
			if (!h) continue;
			for (const auto &block : h->blocks) {
				for (const auto &view : block->messages) {
					if (view->data()->isDeletedByAntiDelete()) {
						owner.requestViewResize(view.get());
					}
				}
			}
			owner.notifyHistoryChangeDelayed(h);
		}
		owner.sendHistoryChangeNotifications();
		controller->widget()->update();
	}
}

void RecordDeletedMessage(const SpyArchiveEntry &entry) {
	EnsureSpyArchiveLoaded();
	const auto now = (entry.deletedAt > 0)
		? entry.deletedAt
		: QDateTime::currentSecsSinceEpoch();
	auto text = entry.text;
	if (text.size() > kMaxSpyTextLen) {
		text = text.left(kMaxSpyTextLen) + u"…"_q;
	}
	for (const auto &existing : gSpyArchive) {
		if (existing.peerId == entry.peerId
			&& existing.msgId == entry.msgId
			&& existing.kind == entry.kind
			&& existing.msgId != 0) {
			return;
		}
		if (existing.kind == entry.kind
			&& !text.isEmpty()
			&& existing.text == text
			&& std::abs(now - existing.deletedAt) <= 5) {
			return;
		}
	}
	auto copy = entry;
	copy.peerTitle = copy.peerTitle.left(kMaxSpyTitleLen);
	copy.senderName = copy.senderName.left(kMaxSpyTitleLen);
	copy.deletedAt = now;
	copy.text = std::move(text);
	gSpyArchive.insert(gSpyArchive.begin(), std::move(copy));
	if (int(gSpyArchive.size()) > kMaxSpyArchiveEntries) {
		gSpyArchive.resize(kMaxSpyArchiveEntries);
	}
	ScheduleSaveSpyArchive();
}

void RecordEditedMessage(const SpyArchiveEntry &entry) {
	EnsureSpyArchiveLoaded();
	const auto now = (entry.deletedAt > 0)
		? entry.deletedAt
		: QDateTime::currentSecsSinceEpoch();
	auto text = entry.text;
	if (text.size() > kMaxSpyTextLen) {
		text = text.left(kMaxSpyTextLen) + u"…"_q;
	}
	if (text.isEmpty()) {
		return;
	}
	for (const auto &existing : gSpyArchive) {
		if (existing.kind == SpyEntryKind::Edited
			&& existing.peerId == entry.peerId
			&& existing.msgId == entry.msgId
			&& existing.msgId != 0
			&& existing.text == text) {
			return;
		}
	}
	auto copy = entry;
	copy.kind = SpyEntryKind::Edited;
	copy.peerTitle = copy.peerTitle.left(kMaxSpyTitleLen);
	copy.senderName = copy.senderName.left(kMaxSpyTitleLen);
	copy.deletedAt = now;
	copy.text = std::move(text);
	gSpyArchive.insert(gSpyArchive.begin(), std::move(copy));
	if (int(gSpyArchive.size()) > kMaxSpyArchiveEntries) {
		gSpyArchive.resize(kMaxSpyArchiveEntries);
	}
	ScheduleSaveSpyArchive();
}

void FlushSpyArchive() {
	if (gSpySaveScheduled) {
		WriteSpyArchiveNow();
	}
}

std::vector<SpyArchiveEntry> GetSpyArchiveEntries() {
	EnsureSpyArchiveLoaded();
	return gSpyArchive;
}

int GetSpyArchiveCount() {
	EnsureSpyArchiveLoaded();
	return int(gSpyArchive.size());
}

void RemoveSpyArchiveEntry(uint64 peerId, int64 msgId, int64 deletedAt) {
	EnsureSpyArchiveLoaded();
	const auto oldSize = gSpyArchive.size();
	gSpyArchive.erase(
		std::remove_if(gSpyArchive.begin(), gSpyArchive.end(), [&](const SpyArchiveEntry &e) {
			return e.peerId == peerId && e.msgId == msgId && e.deletedAt == deletedAt;
		}),
		gSpyArchive.end());
	if (gSpyArchive.size() != oldSize) {
		SaveSpyArchive();
	}
}

void ClearSpyArchive() {
	EnsureSpyArchiveLoaded();
	gSpyArchive.clear();
	SaveSpyArchive();
}

void PruneSpyArchive() {
	const auto days = CurrentConfig().spyAutoCleanDays;
	if (days <= 0 || gSpyArchive.empty()) {
		return;
	}
	const auto cutoff = QDateTime::currentSecsSinceEpoch() - int64(days) * 86400;
	const auto oldSize = gSpyArchive.size();
	gSpyArchive.erase(
		std::remove_if(gSpyArchive.begin(), gSpyArchive.end(), [&](const SpyArchiveEntry &e) {
			return e.deletedAt > 0 && e.deletedAt < cutoff;
		}),
		gSpyArchive.end());
	if (gSpyArchive.size() != oldSize) {
		SaveSpyArchive();
	}
}

QString ExportSpyArchiveJson() {
	EnsureSpyArchiveLoaded();
	QJsonArray arr;
	for (const auto &e : gSpyArchive) {
		QJsonObject obj;
		obj["peerId"] = QString::number(e.peerId);
		obj["msgId"] = static_cast<double>(e.msgId);
		obj["peerTitle"] = e.peerTitle;
		obj["senderName"] = e.senderName;
		obj["text"] = e.text;
		obj["deletedAt"] = static_cast<double>(e.deletedAt);
		obj["kind"] = static_cast<int>(e.kind);
		arr.append(obj);
	}
	QJsonObject root;
	root["format"] = u"pixelgram-spy-backup"_q;
	root["version"] = 1;
	root["entries"] = arr;
	return QString::fromUtf8(QJsonDocument(root).toJson(QJsonDocument::Indented));
}

int ImportSpyArchiveJson(const QString &json) {
	EnsureSpyArchiveLoaded();
	const auto bytes = json.toUtf8();
	if (bytes.size() > kMaxSpyImportBytes) {
		return -1;
	}
	const auto doc = QJsonDocument::fromJson(bytes);
	if (!doc.isObject()) {
		return -1;
	}
	const auto arr = doc.object()["entries"].toArray();
	auto added = 0;
	for (const auto &val : arr) {
		if (int(gSpyArchive.size()) >= kMaxSpyArchiveEntries) {
			break;
		}
		const auto obj = val.toObject();
		SpyArchiveEntry e;
		e.peerId = obj["peerId"].toString().toULongLong();
		e.msgId = static_cast<int64>(obj["msgId"].toDouble());
		e.peerTitle = obj["peerTitle"].toString().left(kMaxSpyTitleLen);
		e.senderName = obj["senderName"].toString().left(kMaxSpyTitleLen);
		e.text = obj["text"].toString().left(kMaxSpyTextLen);
		e.deletedAt = static_cast<int64>(obj["deletedAt"].toDouble());
		e.kind = static_cast<SpyEntryKind>(std::clamp(obj["kind"].toInt(0), 0, 2));
		if (e.text.isEmpty() && e.peerTitle.isEmpty()) {
			continue;
		}
		auto exists = false;
		for (const auto &cur : gSpyArchive) {
			if (e.msgId != 0
				&& cur.peerId == e.peerId
				&& cur.msgId == e.msgId
				&& cur.kind == e.kind
				&& cur.text == e.text) {
				exists = true;
				break;
			}
		}
		if (!exists) {
			gSpyArchive.push_back(std::move(e));
			++added;
		}
	}
	if (int(gSpyArchive.size()) > kMaxSpyArchiveEntries) {
		gSpyArchive.resize(kMaxSpyArchiveEntries);
	}
	if (added > 0) {
		SaveSpyArchive();
	}
	return added;
}

QString ExportConfigJson() {
	SaveConfig();
	QFile file(ConfigFilePath());
	if (file.open(QIODevice::ReadOnly)) {
		const auto doc = QJsonDocument::fromJson(file.readAll());
		if (doc.isObject()) {
			auto obj = doc.object();
			obj.remove("chatLockPinHash");
			obj.remove("chatLockPinSalt");
			obj.remove("lockedChatIds");
			obj.remove("firebaseRefreshToken");
			return QString::fromUtf8(QJsonDocument(obj).toJson(QJsonDocument::Indented));
		}
	}
	return QString();
}

QStringList DetectSecuritySensitiveConfigChanges(const QString &json) {
	QStringList changes;
	const auto bytes = json.toUtf8();
	if (bytes.size() > kMaxConfigImportBytes) {
		return changes;
	}
	const auto doc = QJsonDocument::fromJson(bytes);
	if (!doc.isObject()) {
		return changes;
	}
	const auto root = doc.object();
	const auto &cfg = CurrentConfig();
	if (root.contains("wsProxyDisableTls")
		&& root["wsProxyDisableTls"].toBool() != cfg.wsProxyDisableTls) {
		changes.append(Tr(u"Отключение TLS для WS-Proxy"_q, u"Disable TLS for WS-Proxy"_q));
	}
	if (root.contains("wsProxyCustomDomain")) {
		const auto dom = root["wsProxyCustomDomain"].toString().trimmed().toLower();
		if (dom != cfg.wsProxyCustomDomain) {
			changes.append(Tr(u"Свой домен WS-Proxy"_q, u"Custom WS-Proxy domain"_q));
		}
	}
	if (root.contains("wsProxyPort")) {
		const auto p = root["wsProxyPort"].toInt();
		const auto norm = (p == 443 || p <= 0 || p > 65535) ? 1443 : p;
		if (norm != cfg.wsProxyPort) {
			changes.append(Tr(u"Порт WS-Proxy"_q, u"WS-Proxy port"_q));
		}
	}
	if (root.contains("linkGuardCheckEnabled")
		&& root["linkGuardCheckEnabled"].toBool() != cfg.linkGuardCheckEnabled) {
		changes.append(Tr(u"Проверка ссылок Link Guard"_q, u"Link Guard inspection"_q));
	}
	if (root.contains("linkGuardWhitelist")) {
		std::vector<QString> nextWl;
		for (const auto &v : root["linkGuardWhitelist"].toArray()) {
			if (int(nextWl.size()) >= kMaxWhitelistEntries) break;
			const auto d = v.toString().trimmed().toLower();
			if (!d.isEmpty() && d.size() <= 253) nextWl.push_back(d);
		}
		if (nextWl != cfg.linkGuardWhitelist) {
			changes.append(Tr(u"Исключения Link Guard (whitelist)"_q, u"Link Guard whitelist"_q));
		}
	}
	if (root.contains("bypassProtection")
		&& root["bypassProtection"].toBool() != cfg.bypassProtection) {
		changes.append(Tr(u"Обход запрета копирования"_q, u"Bypass copy protection"_q));
	}
	return changes;
}

bool ImportConfigJson(const QString &json) {
	const auto bytes = json.toUtf8();
	if (bytes.size() > kMaxConfigImportBytes) {
		return false;
	}
	const auto doc = QJsonDocument::fromJson(bytes);
	if (!doc.isObject()) {
		return false;
	}
	const auto root = doc.object();
	if (root.contains("wsProxyPort")) {
		const auto p = root["wsProxyPort"].toInt();
		if (p <= 0 || p > 65535) {
			return false;
		}
	}
	if (root.contains("wsProxyCustomDomain")) {
		if (!IsValidWsProxyCustomDomain(root["wsProxyCustomDomain"].toString())) {
			return false;
		}
	}
	QSaveFile file(ConfigFilePath());
	if (!file.open(QIODevice::WriteOnly)) {
		return false;
	}
	const auto data = QJsonDocument(root).toJson(QJsonDocument::Indented);
	if (file.write(data) != data.size() || !file.commit()) {
		return false;
	}
	loaded = false;
	globalConfig = Config();
	LoadConfig();
	SaveConfig();
	return true;
}

void ResetConfigToDefaults() {
	const auto secret = globalConfig.wsProxySecret;
	globalConfig = Config();
	liteMode = false;
	globalConfig.wsProxySecret = secret.isEmpty() ? GenerateRandomSecret() : secret;
	SaveConfig();
}

bool OfferSplitOversizedFile(
		not_null<Window::SessionController*> controller,
		const QString &filePath,
		Fn<void(QStringList)> onSplitReady) {
	if (filePath.isEmpty() || !onSplitReady) {
		return false;
	}
	const auto fi = QFileInfo(filePath);
	if (!fi.exists() || !fi.isFile() || !fi.isReadable()) {
		return false;
	}
	const auto fileSize = fi.size();
	const auto realPremium = controller->session().user()->hasRealServerPremium();
	const auto realLimit = realPremium ? kFileSizePremiumLimit : kFileSizeLimit;
	if (fileSize <= realLimit) {
		return false;
	}
	const auto partSize = realPremium
		? (int64(3900) * 1024 * 1024)
		: (int64(1950) * 1024 * 1024);
	const auto partsCount = int((fileSize + partSize - 1) / partSize);
	if (partsCount < 2 || partsCount > 99) {
		return false;
	}

	const auto fileName = fi.fileName();
	const auto sizeGb = QString::number(double(fileSize) / (1024.0 * 1024.0 * 1024.0), 'f', 2);
	const auto limitLabel = realPremium ? Tr(u"4 ГБ"_q, u"4 GB"_q) : Tr(u"2 ГБ"_q, u"2 GB"_q);
	const auto partGb = realPremium ? Tr(u"3.81 ГБ"_q, u"3.81 GB"_q) : Tr(u"1.90 ГБ"_q, u"1.90 GB"_q);
	const auto lastSuffix = QString::fromLatin1(".%1").arg(partsCount, 3, 10, QLatin1Char('0'));
	const auto text = Tr(
		u"Файл «%1» (%2 ГБ) превышает реальный лимит Telegram (%3).\n\n"
		"Нарезать его локально на %4 ч. (.001 … %5, до %6 каждая) и отправить?\n\n"
		"Собрать обратно можно в 7-Zip, WinRAR или командой copy /b."_q,
		u"File \"%1\" (%2 GB) exceeds Telegram's real limit (%3).\n\n"
		"Split it locally into %4 parts (.001 … %5, up to %6 each) and send?\n\n"
		"It can be merged back with 7-Zip, WinRAR, or copy /b."_q)
		.arg(fileName, sizeGb, limitLabel, QString::number(partsCount), lastSuffix, partGb);

	const auto weak = base::make_weak(controller);
	controller->show(Ui::MakeConfirmBox({
		.text = rpl::single(text),
		.confirmed = [=, onSplitReady = std::move(onSplitReady)](Fn<void()> close) mutable {
			close();
			if (const auto strong = weak.get()) {
				strong->showToast(Tr(u"Нарезаю «%1» на %2 ч...."_q, u"Splitting \"%1\" into %2 parts…"_q).arg(fileName).arg(partsCount));
			}
			crl::async([=, onSplitReady = std::move(onSplitReady)]() mutable {
				const auto splitRootPath = QDir::tempPath() + u"/PixelGramSplit"_q;
				QDir splitRoot(splitRootPath);
				splitRoot.mkpath(u"."_q);

				// Clean up old split folders older than 24 hours
				const auto nowMs = QDateTime::currentMSecsSinceEpoch();
				for (const auto &entry : splitRoot.entryInfoList(QDir::Dirs | QDir::NoDotAndDotDot)) {
					if (nowMs - entry.lastModified().toMSecsSinceEpoch() > 24LL * 3600 * 1000) {
						QDir(entry.absoluteFilePath()).removeRecursively();
					}
				}

				const auto storage = QStorageInfo(splitRootPath);
				if (storage.isValid() && storage.bytesAvailable() > 0
					&& storage.bytesAvailable() < fileSize + (int64(64) * 1024 * 1024)) {
					crl::on_main(weak, [weak] {
						if (const auto strong = weak.get()) {
							strong->showToast(Tr(
								u"Недостаточно места на диске (Temp) для нарезки файла"_q,
								u"Not enough free space in Temp folder to split file"_q));
						}
					});
					return;
				}

				const auto jobDirPath = splitRootPath + u"/"_q + QString::number(nowMs);
				QDir().mkpath(jobDirPath);

				QFile src(filePath);
				if (!src.open(QIODevice::ReadOnly)) {
					QDir(jobDirPath).removeRecursively();
					crl::on_main(weak, [weak] {
						if (const auto strong = weak.get()) {
							strong->showToast(Tr(u"Не удалось открыть файл для нарезки"_q, u"Failed to open file for splitting"_q));
						}
					});
					return;
				}

				constexpr auto kBufSize = 4 * 1024 * 1024;
				QByteArray buf(kBufSize, Qt::Uninitialized);
				QStringList partPaths;
				partPaths.reserve(partsCount);
				bool ok = true;

				for (int idx = 1; idx <= partsCount && ok; ++idx) {
					const auto partName = fileName
						+ QString::fromLatin1(".%1").arg(idx, 3, 10, QLatin1Char('0'));
					const auto partPath = jobDirPath + u"/"_q + partName;
					QFile dst(partPath);
					if (!dst.open(QIODevice::WriteOnly)) {
						ok = false;
						break;
					}
					int64 remaining = partSize;
					while (remaining > 0 && !src.atEnd()) {
						const auto toRead = std::min<int64>(remaining, kBufSize);
						const auto n = src.read(buf.data(), toRead);
						if (n < 0) {
							ok = false;
							break;
						}
						if (n == 0) {
							break;
						}
						if (dst.write(buf.constData(), n) != n) {
							ok = false;
							break;
						}
						remaining -= n;
					}
					dst.close();
					if (ok && QFileInfo(partPath).size() > 0) {
						partPaths.push_back(partPath);
					}
				}
				src.close();

				if (!ok || partPaths.isEmpty()) {
					QDir(jobDirPath).removeRecursively();
					crl::on_main(weak, [weak] {
						if (const auto strong = weak.get()) {
							strong->showToast(Tr(u"Ошибка при нарезке файла"_q, u"Error while splitting file"_q));
						}
					});
					return;
				}

				crl::on_main(weak, [weak, partPaths = std::move(partPaths), onSplitReady = std::move(onSplitReady)]() mutable {
					if (const auto strong = weak.get()) {
						strong->showToast(Tr(u"Файл нарезан на %1 ч."_q, u"File split into %1 parts"_q).arg(partPaths.size()));
						onSplitReady(std::move(partPaths));
					}
				});
			});
		},
		.confirmText = rpl::single(Tr(u"Нарезать и отправить"_q, u"Split & Send"_q)),
	}));
	return true;
}

namespace {

constexpr auto kLatestReleaseApiUrl = "https://api.github.com/repos/anglezz-awp/PixelGram/releases/latest";
std::optional<UpdateInfo> gAvailableUpdate;
bool gLaunchCheckScheduled = false;
bool gUpdateCheckInFlight = false;
bool gUpdateDownloadInFlight = false;

QString NormalizeVersionTag(const QString &raw) {
	auto s = raw.trimmed();
	if (s.startsWith(QLatin1Char('v')) || s.startsWith(QLatin1Char('V'))) {
		s = s.mid(1);
	}
	return s;
}

int CompareVersions(const QString &a, const QString &b) {
	const auto pa = NormalizeVersionTag(a).split(QLatin1Char('.'));
	const auto pb = NormalizeVersionTag(b).split(QLatin1Char('.'));
	const auto n = std::max(pa.size(), pb.size());
	for (int i = 0; i < n; ++i) {
		const auto va = (i < pa.size()) ? pa[i].toInt() : 0;
		const auto vb = (i < pb.size()) ? pb[i].toInt() : 0;
		if (va != vb) {
			return (va < vb) ? -1 : 1;
		}
	}
	return 0;
}

bool IsTrustedGitHubUrl(const QUrl &url) {
	if (!url.isValid() || url.scheme().compare(u"https"_q, Qt::CaseInsensitive) != 0) {
		return false;
	}
	const auto host = url.host().toLower();
	return host == u"github.com"_q
		|| host == u"api.github.com"_q
		|| host == u"objects.githubusercontent.com"_q
		|| host == u"release-assets.githubusercontent.com"_q
		|| host == u"github-releases.githubusercontent.com"_q
		|| host.endsWith(u".githubusercontent.com"_q);
}

bool IsInstalledViaSetup() {
#ifdef Q_OS_WIN
	const auto appDir = QCoreApplication::applicationDirPath();
	return QFile::exists(appDir + u"/unins000.exe"_q);
#else
	return false;
#endif
}

#ifdef Q_OS_LINUX
bool IsRunningAsAppImage() {
	return qEnvironmentVariableIsSet("APPIMAGE")
		&& !qEnvironmentVariable("APPIMAGE").trimmed().isEmpty();
}

QString LinuxUpdateTargetPath() {
	if (IsRunningAsAppImage()) {
		return qEnvironmentVariable("APPIMAGE").trimmed();
	}
	return QCoreApplication::applicationFilePath();
}

bool IsLinuxSelfUpdateWritable() {
	const auto target = LinuxUpdateTargetPath();
	if (target.isEmpty()) {
		return false;
	}
	const QFileInfo targetInfo(target);
	const QFileInfo dirInfo(targetInfo.absolutePath());
	return dirInfo.exists() && dirInfo.isWritable()
		&& (!targetInfo.exists() || targetInfo.isWritable());
}
#endif

QString FormatBytesShort(int64 bytes) {
	if (bytes <= 0) {
		return QString();
	}
	return QString::number(double(bytes) / (1024.0 * 1024.0), 'f', 1) + Tr(u" МБ"_q, u" MB"_q);
}

QString ComputeFileSha256Hex(const QString &path) {
	QFile f(path);
	if (!f.open(QIODevice::ReadOnly)) {
		return QString();
	}
	QCryptographicHash hash(QCryptographicHash::Sha256);
	QByteArray buf(1024 * 1024, Qt::Uninitialized);
	while (!f.atEnd()) {
		const auto n = f.read(buf.data(), buf.size());
		if (n < 0) {
			return QString();
		}
		if (n > 0) {
			hash.addData(QByteArrayView(buf.constData(), n));
		}
	}
	return QString::fromLatin1(hash.result().toHex()).toUpper();
}

QString ParseExpectedSha256(const QByteArray &sumsBytes, const QString &assetName) {
	const auto text = QString::fromUtf8(sumsBytes);
	for (const auto &line : text.split(QLatin1Char('\n'))) {
		const auto trimmed = line.trimmed();
		if (trimmed.isEmpty()) {
			continue;
		}
		const auto parts = trimmed.split(QRegularExpression(u"\\s+"_q), Qt::SkipEmptyParts);
		if (parts.size() >= 2 && parts[1].compare(assetName, Qt::CaseInsensitive) == 0) {
			const auto hex = parts[0].toUpper();
			if (hex.size() == 64) {
				return hex;
			}
		}
	}
	return QString();
}

void StartUpdateDownloadAndInstall(
		not_null<Window::SessionController*> controller,
		const UpdateInfo &info) {
	if (gUpdateDownloadInFlight) {
		controller->showToast(Tr(u"Загрузка обновления уже идёт"_q, u"Update download is already in progress"_q));
		return;
	}
	const auto assetUrl = QUrl(info.assetUrl);
	if (!IsTrustedGitHubUrl(assetUrl)) {
		controller->showToast(Tr(u"Недоверенный URL обновления"_q, u"Untrusted update URL"_q));
		return;
	}
	gUpdateDownloadInFlight = true;

	const auto weak = base::make_weak(controller);
	const auto statusVar = std::make_shared<rpl::variable<QString>>(
		Tr(u"Подготовка к загрузке PixelGram %1…"_q, u"Preparing to download PixelGram %1…"_q).arg(info.version));
	const auto cancelled = std::make_shared<std::atomic<bool>>(false);
	const auto nam = new QNetworkAccessManager();
	const auto activeReply = std::make_shared<QPointer<QNetworkReply>>();

	const auto updateDir = QDir::tempPath() + u"/PixelGramUpdate"_q;
	QDir().mkpath(updateDir);
	const auto dstPath = updateDir + u"/"_q + info.assetName;
	QFile::remove(dstPath);

	const auto finishCleanup = [=] {
		gUpdateDownloadInFlight = false;
		if (const auto r = activeReply->data()) {
			r->abort();
			r->deleteLater();
		}
		nam->deleteLater();
	};

	const auto boxWeak = std::make_shared<QPointer<Ui::GenericBox>>();
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		*boxWeak = box.get();
		box->setTitle(rpl::single(Tr(u"Обновление PixelGram %1"_q, u"PixelGram %1 Update"_q).arg(info.version)));
		box->setWidth(st::boxWidth);
		box->addRow(
			object_ptr<Ui::FlatLabel>(
				box,
				statusVar->value(),
				st::boxLabel));
		box->addButton(rpl::single(Tr(u"Отмена"_q, u"Cancel"_q)), [=] {
			cancelled->store(true);
			if (const auto r = activeReply->data()) {
				r->abort();
			}
			box->closeBox();
		});
		box->boxClosing() | rpl::on_next([=] {
			cancelled->store(true);
			if (const auto r = activeReply->data()) {
				r->abort();
			}
		}, box->lifetime());
	}));

	const auto verifyAndLaunch = [=](const QString &expectedSha) {
		if (cancelled->load()) {
			QFile::remove(dstPath);
			finishCleanup();
			return;
		}
		*statusVar = Tr(u"Проверка контрольной суммы SHA-256…"_q, u"Verifying SHA-256 checksum…"_q);
		crl::async([=] {
			const auto actualSha = ComputeFileSha256Hex(dstPath);
			const auto shaOk = expectedSha.isEmpty()
				|| (!actualSha.isEmpty() && actualSha.compare(expectedSha, Qt::CaseInsensitive) == 0);
			crl::on_main(weak, [=] {
				if (cancelled->load()) {
					QFile::remove(dstPath);
					finishCleanup();
					return;
				}
				if (!shaOk) {
					QFile::remove(dstPath);
					if (const auto b = boxWeak->data()) {
						b->closeBox();
					}
					if (const auto strong = weak.get()) {
						strong->showToast(Tr(u"Ошибка проверки SHA-256! Загрузка отменена."_q, u"SHA-256 verification failed. Update cancelled."_q));
					}
					finishCleanup();
					return;
				}

				*statusVar = Tr(u"Запуск установки и перезапуск…"_q, u"Launching installer and restarting…"_q);
				auto &cfg = CurrentConfig();
				cfg.installedUpdateTag = info.tagName;
				if (!actualSha.isEmpty()) {
					cfg.installedAssetSha256 = actualSha.toLower();
				}
				SaveConfig();

				bool launched = false;
#ifdef Q_OS_WIN
				if (!info.isPortable) {
					launched = QProcess::startDetached(
						dstPath,
						{ u"/SILENT"_q, u"/CLOSEAPPLICATIONS"_q, u"/RESTARTAPPLICATIONS"_q });
				} else {
					const auto appDir = QDir::toNativeSeparators(QCoreApplication::applicationDirPath());
					const auto currentExe = QDir::toNativeSeparators(QCoreApplication::applicationFilePath());
					const auto zipNative = QDir::toNativeSeparators(dstPath);
					const auto extractDir = QDir::toNativeSeparators(updateDir + u"/extracted"_q);
					const auto scriptPath = updateDir + u"/apply_update.ps1"_q;
					const auto pid = QCoreApplication::applicationPid();
					const auto ps = uR"(
$pidToWait = %1
try { Wait-Process -Id $pidToWait -Timeout 30 -ErrorAction SilentlyContinue } catch {}
Start-Sleep -Milliseconds 700
if (Test-Path '%2') { Remove-Item '%2' -Recurse -Force -ErrorAction SilentlyContinue }
Expand-Archive -Path '%3' -DestinationPath '%2' -Force
$newExe = Get-ChildItem '%2' -Recurse -Filter 'PixelGram.exe' | Select-Object -First 1
if (-not $newExe) { $newExe = Get-ChildItem '%2' -Recurse -Filter 'Telegram.exe' | Select-Object -First 1 }
if ($newExe) {
  Copy-Item $newExe.FullName '%4' -Force
  $alt1 = Join-Path '%5' 'PixelGram.exe'
  $alt2 = Join-Path '%5' 'Telegram.exe'
  if ((Test-Path $alt1) -and ($alt1 -ne '%4')) { Copy-Item $newExe.FullName $alt1 -Force -ErrorAction SilentlyContinue }
  if ((Test-Path $alt2) -and ($alt2 -ne '%4')) { Copy-Item $newExe.FullName $alt2 -Force -ErrorAction SilentlyContinue }
  Start-Process '%4'
}
Remove-Item '%2' -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item '%3' -Force -ErrorAction SilentlyContinue
)"_q.arg(QString::number(pid), extractDir, zipNative, currentExe, appDir);
					QFile sf(scriptPath);
					if (sf.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
						sf.write(ps.toUtf8());
						sf.close();
						launched = QProcess::startDetached(
							u"powershell.exe"_q,
							{ u"-NoProfile"_q, u"-ExecutionPolicy"_q, u"Bypass"_q, u"-WindowStyle"_q, u"Hidden"_q, u"-File"_q, QDir::toNativeSeparators(scriptPath) });
					}
				}
#elif defined(Q_OS_LINUX)
				const auto shellQuote = [](QString s) {
					s.replace(QLatin1Char('\''), u"'\\''"_q);
					return QLatin1Char('\'') + s + QLatin1Char('\'');
				};
				const auto pid = QCoreApplication::applicationPid();
				const auto targetPath = LinuxUpdateTargetPath();
				const auto scriptPath = updateDir + u"/apply_update.sh"_q;
				const auto extractDir = updateDir + u"/extracted"_q;
				QString sh;
				if (info.assetName.endsWith(u".AppImage"_q, Qt::CaseInsensitive) && IsRunningAsAppImage()) {
					sh = uR"PGSH(#!/bin/sh
PID=%1
NEW_FILE=%2
TARGET=%3
i=0
while kill -0 "$PID" 2>/dev/null && [ "$i" -lt 60 ]; do
  sleep 0.5
  i=$((i + 1))
done
chmod +x "$NEW_FILE"
mv -f "$NEW_FILE" "$TARGET"
chmod +x "$TARGET"
nohup "$TARGET" >/dev/null 2>&1 &
rm -f "$0"
)PGSH"_q.arg(
						QString::number(pid),
						shellQuote(dstPath),
						shellQuote(targetPath));
				} else {
					sh = uR"PGSH(#!/bin/sh
PID=%1
ARCHIVE=%2
EXTRACT_DIR=%3
TARGET=%4
i=0
while kill -0 "$PID" 2>/dev/null && [ "$i" -lt 60 ]; do
  sleep 0.5
  i=$((i + 1))
done
rm -rf "$EXTRACT_DIR"
mkdir -p "$EXTRACT_DIR"
tar -xJf "$ARCHIVE" -C "$EXTRACT_DIR"
NEW_BIN="$(find "$EXTRACT_DIR" -maxdepth 3 -type f \( -name 'PixelGram' -o -name 'Telegram' \) | head -n 1)"
if [ -n "$NEW_BIN" ]; then
  chmod +x "$NEW_BIN"
  mv -f "$NEW_BIN" "$TARGET"
  chmod +x "$TARGET"
  nohup "$TARGET" >/dev/null 2>&1 &
fi
rm -rf "$EXTRACT_DIR" "$ARCHIVE" "$0"
)PGSH"_q.arg(
						QString::number(pid),
						shellQuote(dstPath),
						shellQuote(extractDir),
						shellQuote(targetPath));
				}
				QFile sf(scriptPath);
				if (sf.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
					sf.write(sh.toUtf8());
					sf.close();
					sf.setPermissions(QFileDevice::ReadOwner | QFileDevice::WriteOwner | QFileDevice::ExeOwner);
					launched = QProcess::startDetached(u"/bin/sh"_q, { scriptPath });
				}
#endif

				if (const auto b = boxWeak->data()) {
					b->closeBox();
				}
				finishCleanup();
				if (launched) {
					Core::Quit();
				} else if (const auto strong = weak.get()) {
					strong->showToast(Tr(u"Не удалось запустить установщик обновления"_q, u"Failed to launch update installer"_q));
				}
			});
		});
	};

	const auto startFileDownload = [=](const QString &expectedSha) {
		if (cancelled->load()) {
			finishCleanup();
			return;
		}
		QNetworkRequest req(assetUrl);
		req.setRawHeader("User-Agent", "PixelGram-Desktop-Updater");
		req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
		const auto reply = nam->get(req);
		*activeReply = reply;

		const auto outFile = std::make_shared<QFile>(dstPath);
		if (!outFile->open(QIODevice::WriteOnly | QIODevice::Truncate)) {
			reply->abort();
			reply->deleteLater();
			if (const auto b = boxWeak->data()) {
				b->closeBox();
			}
			if (const auto strong = weak.get()) {
				strong->showToast(Tr(u"Не удалось создать временный файл обновления"_q, u"Failed to create temporary update file"_q));
			}
			finishCleanup();
			return;
		}

		QObject::connect(reply, &QNetworkReply::readyRead, [reply, outFile, cancelled] {
			if (!cancelled->load() && outFile->isOpen()) {
				outFile->write(reply->readAll());
			}
		});
		QObject::connect(reply, &QNetworkReply::downloadProgress, [statusVar, info](qint64 received, qint64 total) {
			const auto effectiveTotal = (total > 0) ? total : info.assetSize;
			if (effectiveTotal > 0) {
				const auto pct = int(std::clamp((received * 100) / effectiveTotal, qint64(0), qint64(100)));
				*statusVar = Tr(u"Скачивание %1% (%2 / %3)"_q, u"Downloading %1% (%2 / %3)"_q)
					.arg(pct)
					.arg(FormatBytesShort(received), FormatBytesShort(effectiveTotal));
			} else {
				*statusVar = Tr(u"Скачивание (%1)…"_q, u"Downloading (%1)…"_q).arg(FormatBytesShort(received));
			}
		});
		QObject::connect(reply, &QNetworkReply::finished, [=] {
			if (outFile->isOpen()) {
				outFile->write(reply->readAll());
				outFile->flush();
				outFile->close();
			}
			const auto err = reply->error();
			const auto finalUrl = reply->url();
			reply->deleteLater();
			*activeReply = nullptr;

			if (cancelled->load()) {
				QFile::remove(dstPath);
				finishCleanup();
				return;
			}
			if (err != QNetworkReply::NoError || !IsTrustedGitHubUrl(finalUrl)) {
				QFile::remove(dstPath);
				if (const auto b = boxWeak->data()) {
					b->closeBox();
				}
				if (const auto strong = weak.get()) {
					strong->showToast(Tr(u"Ошибка загрузки обновления"_q, u"Failed to download update"_q));
				}
				finishCleanup();
				return;
			}
			verifyAndLaunch(expectedSha);
		});
	};

	const auto sumsUrl = QUrl(info.sumsUrl);
	if (!info.sumsUrl.isEmpty() && IsTrustedGitHubUrl(sumsUrl)) {
		QNetworkRequest sreq(sumsUrl);
		sreq.setRawHeader("User-Agent", "PixelGram-Desktop-Updater");
		sreq.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
		const auto sreply = nam->get(sreq);
		*activeReply = sreply;
		QObject::connect(sreply, &QNetworkReply::finished, [=] {
			const auto data = (sreply->error() == QNetworkReply::NoError) ? sreply->readAll() : QByteArray();
			sreply->deleteLater();
			*activeReply = nullptr;
			const auto expected = ParseExpectedSha256(data, info.assetName);
			startFileDownload(expected);
		});
	} else {
		startFileDownload(QString());
	}
}

void FetchLatestRelease(
		not_null<Window::SessionController*> controller,
		bool interactive,
		bool showUpToDateToast) {
	if (gUpdateCheckInFlight) {
		return;
	}
	gUpdateCheckInFlight = true;
	const auto weak = base::make_weak(controller);
	const auto nam = new QNetworkAccessManager();
	QNetworkRequest req(QUrl(QString::fromLatin1(kLatestReleaseApiUrl)));
	req.setRawHeader("Accept", "application/vnd.github+json");
	req.setRawHeader("User-Agent", "PixelGram-Desktop-Updater");
	req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);

	const auto reply = nam->get(req);
	QObject::connect(reply, &QNetworkReply::finished, [=] {
		gUpdateCheckInFlight = false;
		const auto err = reply->error();
		const auto body = (err == QNetworkReply::NoError) ? reply->readAll() : QByteArray();
		reply->deleteLater();
		nam->deleteLater();

		const auto strong = weak.get();
		if (!strong) {
			return;
		}
		if (err != QNetworkReply::NoError || body.isEmpty()) {
			if (interactive) {
				strong->showToast(Tr(u"Не удалось проверить обновления (проверь соединение)"_q, u"Failed to check for updates (check connection)"_q));
			}
			return;
		}
		const auto doc = QJsonDocument::fromJson(body);
		if (!doc.isObject()) {
			if (interactive) {
				strong->showToast(Tr(u"Ошибка чтения данных релиза"_q, u"Failed to parse release metadata"_q));
			}
			return;
		}
		const auto obj = doc.object();
		const auto tagName = obj["tag_name"].toString();
		const auto remoteVer = NormalizeVersionTag(tagName);
		if (remoteVer.isEmpty()) {
			return;
		}

#ifdef Q_OS_LINUX
		const auto preferAppImage = IsRunningAsAppImage();
		const auto wantName = preferAppImage
			? u"PixelGram-Linux-x64.AppImage"_q
			: u"PixelGram-Linux-x64.tar.xz"_q;
		const auto fallbackName = preferAppImage
			? u"PixelGram-Linux-x64.tar.xz"_q
			: u"PixelGram-Linux-x64.AppImage"_q;
#else
		const auto preferSetup = IsInstalledViaSetup();
		const auto wantName = preferSetup
			? u"PixelGram-Windows-x64-setup.exe"_q
			: u"PixelGram-Windows-x64-portable.zip"_q;
		const auto fallbackName = preferSetup
			? u"PixelGram-Windows-x64-portable.zip"_q
			: u"PixelGram-Windows-x64-setup.exe"_q;
#endif

		UpdateInfo found;
		found.tagName = tagName;
		found.version = remoteVer;
		QString fallbackUrl;
		int64 fallbackSize = 0;

		for (const auto &v : obj["assets"].toArray()) {
			const auto a = v.toObject();
			const auto name = a["name"].toString();
			const auto dl = a["browser_download_url"].toString();
			const auto sz = int64(a["size"].toDouble());
			if (name.compare(wantName, Qt::CaseInsensitive) == 0) {
				found.assetName = name;
				found.assetUrl = dl;
				found.assetSize = sz;
				found.isPortable = name.endsWith(u".zip"_q, Qt::CaseInsensitive)
					|| name.endsWith(u".tar.xz"_q, Qt::CaseInsensitive)
					|| name.endsWith(u".AppImage"_q, Qt::CaseInsensitive);
			} else if (name.compare(fallbackName, Qt::CaseInsensitive) == 0) {
				fallbackUrl = dl;
				fallbackSize = sz;
			} else if (name.startsWith(u"SHA256SUMS"_q, Qt::CaseInsensitive)
				&& name.endsWith(u".txt"_q, Qt::CaseInsensitive)) {
				found.sumsUrl = dl;
			}
		}
		if (found.assetUrl.isEmpty() && !fallbackUrl.isEmpty()) {
			found.assetName = fallbackName;
			found.assetUrl = fallbackUrl;
			found.assetSize = fallbackSize;
			found.isPortable = fallbackName.endsWith(u".zip"_q, Qt::CaseInsensitive)
				|| fallbackName.endsWith(u".tar.xz"_q, Qt::CaseInsensitive)
				|| fallbackName.endsWith(u".AppImage"_q, Qt::CaseInsensitive);
		}

		const auto alreadyUpToDate = [&] {
			gAvailableUpdate.reset();
			if (interactive && showUpToDateToast) {
				strong->showToast(Tr(
					u"Установлена последняя версия PixelGram %1"_q,
					u"PixelGram %1 is up to date"_q).arg(CurrentDesktopVersion()));
			}
		};

		if (CompareVersions(CurrentDesktopVersion(), remoteVer) >= 0 || found.assetUrl.isEmpty()) {
			alreadyUpToDate();
			return;
		}

		const auto &cfgCheck = CurrentConfig();

		const auto finalizeFound = [weak, found, interactive, showUpToDateToast, tagName](const QString &remoteSha) {
			const auto st = weak.get();
			if (!st) {
				return;
			}
			auto &cfg = CurrentConfig();
			const auto hasBothSha = !remoteSha.isEmpty() && !cfg.installedAssetSha256.isEmpty();
			if ((hasBothSha && remoteSha.compare(cfg.installedAssetSha256, Qt::CaseInsensitive) == 0)
				|| (!hasBothSha && cfg.installedUpdateTag == tagName)) {
				gAvailableUpdate.reset();
				if (interactive && showUpToDateToast) {
					st->showToast(Tr(
						u"Установлена последняя версия PixelGram %1"_q,
						u"PixelGram %1 is up to date"_q).arg(CurrentDesktopVersion()));
				}
				return;
			}

			gAvailableUpdate = found;

			if (!interactive) {
				if (cfg.ignoredUpdateTag == tagName) {
					return;
				}
				if (cfg.snoozedUpdateTag == tagName && cfg.snoozeUpdateLaunches > 0) {
					cfg.snoozeUpdateLaunches--;
					SaveConfig();
					return;
				}
				if (cfg.snoozedUpdateTag != tagName) {
					cfg.snoozedUpdateTag.clear();
					cfg.snoozeUpdateLaunches = 0;
					SaveConfig();
				}
			}

			ShowUpdateDialog(st, found);
		};

		if (!found.sumsUrl.isEmpty()
			&& !cfgCheck.installedAssetSha256.isEmpty()
			&& IsTrustedGitHubUrl(QUrl(found.sumsUrl))) {
			const auto sumNam = new QNetworkAccessManager();
			QNetworkRequest sumReq(QUrl(found.sumsUrl));
			sumReq.setRawHeader("User-Agent", "PixelGram-Desktop-Updater");
			sumReq.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
			const auto sumReply = sumNam->get(sumReq);
			QObject::connect(sumReply, &QNetworkReply::finished, [sumReply, sumNam, found, finalizeFound] {
				const auto data = (sumReply->error() == QNetworkReply::NoError) ? sumReply->readAll() : QByteArray();
				sumReply->deleteLater();
				sumNam->deleteLater();
				const auto remoteSha = ParseExpectedSha256(data, found.assetName);
				finalizeFound(remoteSha);
			});
			return;
		}

		finalizeFound(QString());
	});
}

} // namespace

QString CurrentDesktopVersion() {
	return u"13.6.3"_q;
}

std::optional<UpdateInfo> AvailableUpdate() {
	return gAvailableUpdate;
}

void CheckForUpdatesOnLaunch(not_null<Window::SessionController*> controller) {
	static std::unordered_set<uint64> gSyncedSelfUsers;
	const auto uid = controller->session().userId().bare;
	const auto weak = base::make_weak(controller);
	if (uid >= 10000 && gSyncedSelfUsers.insert(uid).second) {
		QTimer::singleShot(3000, [weak, uid] {
			if (weak.get()) {
				SyncDonorsIfNeeded(true);
				PullOrSyncSelfProfile(uid, true);
			}
		});
	}
	if (gLaunchCheckScheduled) {
		return;
	}
	gLaunchCheckScheduled = true;
	QTimer::singleShot(4500, [weak] {
		if (const auto strong = weak.get()) {
			if (CurrentConfig().autoCheckUpdates) {
				FetchLatestRelease(strong, false, false);
			}
		}
	});
}

void CheckForUpdatesInteractive(
		not_null<Window::SessionController*> controller,
		bool showUpToDateToast) {
	if (gAvailableUpdate) {
		ShowUpdateDialog(controller, *gAvailableUpdate);
		return;
	}
	controller->showToast(Tr(u"Проверка обновлений PixelGram…"_q, u"Checking for PixelGram updates…"_q));
	FetchLatestRelease(controller, true, showUpToDateToast);
}

void ShowUpdateDialog(
		not_null<Window::SessionController*> controller,
		const UpdateInfo &info) {
#ifdef Q_OS_LINUX
	const auto canSelfUpdate = IsLinuxSelfUpdateWritable();
	const auto modeLabel = info.assetName.endsWith(u".AppImage"_q, Qt::CaseInsensitive)
		? u"Linux AppImage"_q
		: u"Linux Portable (.tar.xz)"_q;
#else
	const auto canSelfUpdate = true;
	const auto modeLabel = info.isPortable
		? u"Portable ZIP"_q
		: Tr(u"Установщик Setup"_q, u"Setup Installer"_q);
#endif
	const auto sizeStr = FormatBytesShort(info.assetSize);
	const auto text = canSelfUpdate
		? Tr(
			u"Доступна новая версия PixelGram %1 (установлена %2).\n\n"
			"Пакет: %3%4\n"
			"Контрольная сумма SHA-256 будет проверена автоматически перед установкой."_q,
			u"PixelGram %1 is available (installed: %2).\n\n"
			"Package: %3%4\n"
			"SHA-256 checksum will be verified automatically before installing."_q)
			.arg(
				info.version,
				CurrentDesktopVersion(),
				modeLabel,
				sizeStr.isEmpty() ? QString() : (u" • "_q + sizeStr))
		: Tr(
			u"Доступна новая версия PixelGram %1 (установлена %2).\n\n"
			"PixelGram установлен системно (через пакетный менеджер .deb / AUR). "
			"Обновите его через ваш пакетный менеджер или скачайте новый релиз на GitHub."_q,
			u"PixelGram %1 is available (installed: %2).\n\n"
			"PixelGram is installed system-wide (.deb / AUR). "
			"Please update via your package manager or download the latest release on GitHub."_q)
			.arg(info.version, CurrentDesktopVersion());

	const auto weak = base::make_weak(controller);
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Обновление PixelGram %1"_q, u"PixelGram %1 Update"_q).arg(info.version)));
		box->setWidth(st::boxWidth);
		box->addRow(
			object_ptr<Ui::FlatLabel>(
				box,
				rpl::single(text),
				st::boxLabel));
		box->addButton(
			rpl::single(canSelfUpdate
				? Tr(u"Обновить"_q, u"Update"_q)
				: Tr(u"Открыть релизы"_q, u"Open Releases"_q)),
			[=] {
				box->closeBox();
				if (canSelfUpdate) {
					if (const auto strong = weak.get()) {
						StartUpdateDownloadAndInstall(strong, info);
					}
				} else {
					QDesktopServices::openUrl(QUrl(u"https://github.com/anglezz-awp/PixelGram/releases/latest"_q));
				}
			});
		box->addButton(rpl::single(Tr(u"Не сейчас"_q, u"Later"_q)), [=] {
			auto &cfg = CurrentConfig();
			cfg.snoozedUpdateTag = info.tagName;
			cfg.snoozeUpdateLaunches = 10;
			SaveConfig();
			box->closeBox();
		});
		box->addLeftButton(rpl::single(Tr(u"Пропустить"_q, u"Skip"_q)), [=] {
			auto &cfg = CurrentConfig();
			cfg.ignoredUpdateTag = info.tagName;
			SaveConfig();
			box->closeBox();
		});
	}));
}

// ============================================================================
// Profile Banners & Exclusive PixelGram User Badge (Local + Firebase Firestore)
// ============================================================================
namespace {

constexpr int64 kMaxBannerMediaBytes = 650 * 1024;
constexpr int64 kProfileCacheTtlSecs = 300;
constexpr int64 kDonorsCacheTtlSecs = 300;
constexpr double kPiConst = 3.14159265358979323846;

const QString kDonateUsdtTrc20 = u"TRj1my5R7ge4rcHU7JneYR6nTS3om6hZSg"_q;
const QString kSupportContactHandle = u"@fuckswxgs"_q;
const QString kSupportContactUrl = u"https://t.me/fuckswxgs"_q;

struct CachedRemoteEntry {
	RemoteProfileInfo info;
	int64 fetchedAt = 0;
	bool inFlight = false;
};

struct CachedBadgeEntry {
	bool loaded = false;
	bool exists = false;
	bool badgeEnabled = false;
	QString badgeStyle = u"cherry"_q;
	QString platform;
	int64 updatedAt = 0;
	int64 fetchedAt = 0;
	bool inFlight = false;
};

std::unordered_map<uint64, CachedRemoteEntry> gRemoteProfiles;
std::unordered_map<uint64, CachedBadgeEntry> gRemoteBadges;
bool gBadgeDiskCacheLoaded = false;
bool gBadgeDiskSavePending = false;
int gBadgeInFlightCount = 0;
std::unordered_set<uint64> gRemoteDonorIds;
int64 gLastDonorsFetchAt = 0;
bool gDonorsInFlight = false;
uint64 gLastKnownSelfUserId = 0;
rpl::event_stream<uint64> gProfileUpdatedStream;

QString BadgeDiskCachePath() {
	const auto dir = cWorkingDir() + u"tdata"_q;
	QDir().mkpath(dir);
	return dir + u"/pg_badge_cache.json"_q;
}

void LoadBadgeDiskCacheOnce() {
	if (gBadgeDiskCacheLoaded) {
		return;
	}
	gBadgeDiskCacheLoaded = true;
	QFile f(BadgeDiskCachePath());
	if (!f.open(QIODevice::ReadOnly)) {
		return;
	}
	const auto doc = QJsonDocument::fromJson(f.readAll());
	if (!doc.isObject()) {
		return;
	}
	const auto root = doc.object();
	for (auto it = root.begin(); it != root.end(); ++it) {
		bool okNum = false;
		const auto uid = it.key().toULongLong(&okNum);
		if (!okNum || uid < 10000ULL || !it.value().isObject()) continue;
		const auto obj = it.value().toObject();
		CachedBadgeEntry e;
		e.loaded = true;
		e.exists = obj["e"].toBool(false);
		e.badgeEnabled = obj["b"].toBool(false);
		e.badgeStyle = obj["s"].toString(u"cherry"_q);
		e.platform = obj["p"].toString();
		e.updatedAt = static_cast<int64>(obj["u"].toDouble(0));
		e.fetchedAt = 0; // stale on disk -> displays instantly, refreshes lightly in background
		gRemoteBadges[uid] = std::move(e);
	}
}

void ScheduleSaveBadgeDiskCache() {
	if (gBadgeDiskSavePending) {
		return;
	}
	gBadgeDiskSavePending = true;
	QTimer::singleShot(1500, [] {
		gBadgeDiskSavePending = false;
		QJsonObject root;
		int count = 0;
		for (const auto &[uid, e] : gRemoteBadges) {
			if (!e.loaded) continue;
			if (++count > 600) break;
			QJsonObject obj;
			obj["e"] = e.exists;
			obj["b"] = e.badgeEnabled;
			obj["s"] = e.badgeStyle;
			if (!e.platform.isEmpty()) obj["p"] = e.platform;
			obj["u"] = double(e.updatedAt);
			root[QString::number(uid)] = obj;
		}
		QSaveFile sf(BadgeDiskCachePath());
		if (sf.open(QIODevice::WriteOnly)) {
			sf.write(QJsonDocument(root).toJson(QJsonDocument::Compact));
			sf.commit();
		}
	});
}

[[nodiscard]] double SeamlessUnit(int64 periodMs) {
	if (periodMs <= 0) {
		return 0.0;
	}
	return double(QDateTime::currentMSecsSinceEpoch() % periodMs) / double(periodMs);
}

[[nodiscard]] double SeamlessPhase(int64 periodMs) {
	return SeamlessUnit(periodMs) * kPiConst * 2.0;
}

void PaintBannerWatermarkPill(
		QPainter &p,
		const QRect &rect,
		const QString &label,
		const QColor &strokeColor) {
	auto wf = st::semiboldFont->f;
	wf.setPixelSize(std::max(style::ConvertScale(9), 1));
	wf.setLetterSpacing(QFont::AbsoluteSpacing, 1.4);
	p.setFont(wf);
	const auto fm = QFontMetrics(wf);
	const auto pillW = std::max(
		style::ConvertScale(38),
		fm.horizontalAdvance(label) + style::ConvertScale(16));
	const auto pillH = style::ConvertScale(16);
	const auto pillR = QRectF(
		rect.right() - pillW - style::ConvertScale(12),
		rect.bottom() - pillH - style::ConvertScale(12),
		pillW,
		pillH);
	p.setBrush(QColor(255, 255, 255, 28));
	p.setPen(QPen(strokeColor, 1.));
	p.drawRoundedRect(pillR, pillH / 2., pillH / 2.);
	p.setPen(QColor(255, 248, 224, 215));
	p.drawText(pillR, Qt::AlignCenter, label);
}

QString gFirebaseIdToken;
int64 gFirebaseTokenExpiresAt = 0;
bool gFirebaseAuthInFlight = false;
std::vector<Fn<void(bool)>> gFirebaseAuthWaiters;
QNetworkAccessManager *gProfileNam = nullptr;

QNetworkAccessManager *ProfileNam() {
	if (!gProfileNam) {
		gProfileNam = new QNetworkAccessManager();
	}
	return gProfileNam;
}

QString FirebaseApiKey() {
	return QString::fromLatin1(PIXELGRAM_FIREBASE_API_KEY).trimmed();
}

QString FirebaseProjectId() {
	return QString::fromLatin1(PIXELGRAM_FIREBASE_PROJECT_ID).trimmed();
}

QString BannerCacheDir() {
	const auto dir = cWorkingDir() + u"tdata/pg_banner_cache"_q;
	QDir().mkpath(dir);
	return dir;
}

void EnsureFirebaseAuth(Fn<void(bool)> callback) {
	const auto apiKey = FirebaseApiKey();
	if (apiKey.isEmpty()) {
		if (callback) callback(false);
		return;
	}
	const auto now = QDateTime::currentSecsSinceEpoch();
	if (!gFirebaseIdToken.isEmpty() && now < gFirebaseTokenExpiresAt - 120) {
		if (callback) callback(true);
		return;
	}
	if (callback) {
		gFirebaseAuthWaiters.push_back(std::move(callback));
	}
	if (gFirebaseAuthInFlight) {
		return;
	}
	gFirebaseAuthInFlight = true;

	const auto notifyAll = [](bool ok) {
		gFirebaseAuthInFlight = false;
		auto waiters = std::move(gFirebaseAuthWaiters);
		gFirebaseAuthWaiters.clear();
		for (auto &fn : waiters) {
			if (fn) fn(ok);
		}
	};

	const auto &cfg = CurrentConfig();
	const auto hasRefresh = !cfg.firebaseRefreshToken.isEmpty();
	const auto urlStr = hasRefresh
		? u"https://securetoken.googleapis.com/v1/token?key=%1"_q.arg(apiKey)
		: u"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=%1"_q.arg(apiKey);

	QNetworkRequest req((QUrl(urlStr)));
	req.setHeader(QNetworkRequest::ContentTypeHeader, u"application/json"_q);
	req.setRawHeader("User-Agent", "PixelGram-Desktop");
	QJsonObject payload;
	if (hasRefresh) {
		payload["grant_type"] = u"refresh_token"_q;
		payload["refresh_token"] = cfg.firebaseRefreshToken;
	} else {
		payload["returnSecureToken"] = true;
	}
	const auto reply = ProfileNam()->post(req, QJsonDocument(payload).toJson(QJsonDocument::Compact));
	QObject::connect(reply, &QNetworkReply::finished, [reply, hasRefresh, notifyAll] {
		const auto err = reply->error();
		const auto body = reply->readAll();
		reply->deleteLater();
		if (err != QNetworkReply::NoError) {
			if (hasRefresh) {
				auto &c = CurrentConfig();
				c.firebaseRefreshToken.clear();
				c.firebaseUid.clear();
				SaveConfig();
			}
			notifyAll(false);
			return;
		}
		const auto doc = QJsonDocument::fromJson(body);
		if (!doc.isObject()) {
			notifyAll(false);
			return;
		}
		const auto obj = doc.object();
		const auto idToken = hasRefresh ? obj["id_token"].toString() : obj["idToken"].toString();
		const auto refresh = hasRefresh ? obj["refresh_token"].toString() : obj["refreshToken"].toString();
		const auto uid = hasRefresh ? obj["user_id"].toString() : obj["localId"].toString();
		const auto expiresIn = (hasRefresh ? obj["expires_in"].toString() : obj["expiresIn"].toString()).toLongLong();
		if (idToken.isEmpty() || uid.isEmpty()) {
			notifyAll(false);
			return;
		}
		gFirebaseIdToken = idToken;
		gFirebaseTokenExpiresAt = QDateTime::currentSecsSinceEpoch() + (expiresIn > 60 ? expiresIn : 3600);
		auto &c = CurrentConfig();
		if (!refresh.isEmpty()) c.firebaseRefreshToken = refresh;
		c.firebaseUid = uid;
		SaveConfig();
		notifyAll(true);
	});
}

QJsonObject FsString(const QString &v) {
	return QJsonObject{{ u"stringValue"_q, v }};
}

QJsonObject FsBool(bool v) {
	return QJsonObject{{ u"booleanValue"_q, v }};
}

QJsonObject FsInt(int64 v) {
	return QJsonObject{{ u"integerValue"_q, QString::number(v) }};
}

QString ReadFsString(const QJsonObject &fields, const QString &key, const QString &def = QString()) {
	if (!fields.contains(key)) return def;
	const auto v = fields[key].toObject()["stringValue"];
	return v.isString() ? v.toString() : def;
}

bool ReadFsBool(const QJsonObject &fields, const QString &key, bool def = false) {
	if (!fields.contains(key)) return def;
	const auto v = fields[key].toObject()["booleanValue"];
	return v.isBool() ? v.toBool() : def;
}

int64 ReadFsInt(const QJsonObject &fields, const QString &key, int64 def = 0) {
	if (!fields.contains(key)) return def;
	const auto obj = fields[key].toObject();
	if (obj.contains("integerValue")) {
		const auto v = obj["integerValue"];
		return v.isString() ? v.toString().toLongLong() : static_cast<int64>(v.toDouble());
	}
	return def;
}

QString CurrentClientPlatform() {
#ifdef Q_OS_LINUX
	return u"linux"_q;
#else
	return u"windows"_q;
#endif
}

QString MergePlatforms(const QString &existing, const QString &added) {
	bool hasWin = false;
	bool hasAnd = false;
	bool hasLin = false;
	const auto consume = [&](const QString &raw) {
		for (const auto &part : raw.toLower().split(QLatin1Char(','), Qt::SkipEmptyParts)) {
			const auto t = part.trimmed();
			if (t == u"windows"_q) hasWin = true;
			else if (t == u"android"_q) hasAnd = true;
			else if (t == u"linux"_q) hasLin = true;
		}
	};
	consume(existing);
	consume(added);
	QStringList out;
	if (hasWin) out.push_back(u"windows"_q);
	if (hasAnd) out.push_back(u"android"_q);
	if (hasLin) out.push_back(u"linux"_q);
	return out.join(QLatin1Char(','));
}

QString FormatPlatformSuffix(const UserData *user, const QString &rawPlatform) {
	QString effective = rawPlatform;
	if (user) {
		const auto uid = peerToUser(user->id).bare;
		auto matchesHandle = [&](const QString &target) {
			auto check = [&](const QString &raw) {
				auto u = raw.trimmed().toLower();
				if (u.startsWith(QLatin1Char('@'))) u = u.mid(1);
				return u == target;
			};
			if (check(user->username())) return true;
			for (const auto &extra : user->usernames()) {
				if (check(extra)) return true;
			}
			return false;
		};
		if (uid == 8279794082ULL || matchesHandle(u"fuckswxgs"_q)) {
			effective = u"windows,android,linux"_q;
		} else if (uid == 2040355034ULL || matchesHandle(u"cb1nger"_q)) {
			effective = u"android"_q;
		}
	}
	bool hasWin = false;
	bool hasAnd = false;
	bool hasLin = false;
	for (const auto &part : effective.toLower().split(QLatin1Char(','), Qt::SkipEmptyParts)) {
		const auto t = part.trimmed();
		if (t == u"windows"_q) hasWin = true;
		else if (t == u"android"_q) hasAnd = true;
		else if (t == u"linux"_q) hasLin = true;
	}
	QStringList labels;
	if (hasWin) labels.push_back(u"Windows"_q);
	if (hasAnd) labels.push_back(u"Android"_q);
	if (hasLin) labels.push_back(u"Linux"_q);
	if (labels.isEmpty()) {
		return QString();
	}
	return u" (%1)"_q.arg(labels.join(u", "_q));
}

QString gSelfRemotePlatform;

RemoteProfileInfo BuildSelfProfileInfo(uint64 userId) {
	const auto &cfg = CurrentConfig();
	RemoteProfileInfo info;
	info.userId = userId;
	info.loaded = true;
	info.exists = true;
	info.badgeEnabled = cfg.pixelgramBadgeEnabled;
	info.badgeStyle = cfg.pixelgramBadgeStyle;
	info.platform = MergePlatforms(gSelfRemotePlatform, CurrentClientPlatform());
	info.bannerType = cfg.profileBannerType;
	info.bannerColor = cfg.profileBannerColor;
	info.bannerColor2 = cfg.profileBannerColor2;
	info.bannerPattern = cfg.profileBannerPattern;
	info.bannerMediaPath = cfg.profileBannerLocalPath;
	info.updatedAt = cfg.profileBannerUpdatedAt > 0
		? cfg.profileBannerUpdatedAt
		: QDateTime::currentSecsSinceEpoch();
	return info;
}

QString BannerTypeTitle(const QString &type) {
	if (type == u"solid"_q) return Tr(u"Однотонный"_q, u"Solid color"_q);
	if (type == u"pattern"_q) return Tr(u"Узор / Градиент"_q, u"Pattern / Gradient"_q);
	if (type == u"image"_q) return Tr(u"Картинка"_q, u"Image"_q);
	if (type == u"gif"_q) return u"GIF"_q;
	if (type == u"mp4"_q) return Tr(u"Видео (MP4)"_q, u"Video (MP4)"_q);
	return Tr(u"Нет"_q, u"None"_q);
}

QString BannerPatternTitle(const QString &pat) {
	if (pat == u"grid"_q) return Tr(u"Сетка"_q, u"Grid"_q);
	if (pat == u"dots"_q) return Tr(u"Точки"_q, u"Dots"_q);
	if (pat == u"diagonal"_q) return Tr(u"Диагональ"_q, u"Diagonal"_q);
	if (pat == u"waves"_q) return Tr(u"Волны"_q, u"Waves"_q);
	if (pat == u"circles"_q) return Tr(u"Круги"_q, u"Circles"_q);
	if (pat == u"gradient"_q) return Tr(u"Градиент"_q, u"Gradient"_q);
	if (pat == u"free_sunset"_q) return Tr(u"Закат"_q, u"Sunset Drift"_q);
	if (pat == u"free_ocean"_q) return Tr(u"Ночное море"_q, u"Midnight Wave"_q);
	if (pat == u"donor_gold"_q) return Tr(u"✦ Донатер: Жидкое золото"_q, u"✦ Supporter: Liquid Gold"_q);
	if (pat == u"donor_velvet"_q) return Tr(u"✦ Донатер: Королевский бархат"_q, u"✦ Supporter: Royal Velvet"_q);
	if (pat == u"donor_emerald"_q) return Tr(u"✦ Донатер: Изумруд"_q, u"✦ Supporter: Emerald Silk"_q);
	if (pat == u"donor_pearl"_q) return Tr(u"✦ Донатер: Перламутр"_q, u"✦ Supporter: Rose Pearl"_q);
	if (pat == u"dev_aurora"_q) return Tr(u"★ Dev: Северная призма"_q, u"★ Dev: Aurora Prism"_q);
	if (pat == u"dev_blueprint"_q) return Tr(u"★ Dev: Кибер-сетка"_q, u"★ Dev: Cyber Grid"_q);
	if (pat == u"dev_prism"_q) return Tr(u"★ Dev: Голограмма"_q, u"★ Dev: Holo Prism"_q);
	if (pat == u"dev_matrix"_q) return Tr(u"★ Dev: Неон-пульс"_q, u"★ Dev: Neon Pulse"_q);
	if (pat == u"dev_galaxy"_q) return Tr(u"★ Dev: Квазар"_q, u"★ Dev: Quasar"_q);
	if (pat == u"dev_ember"_q) return Tr(u"★ Dev: Плазма-волна"_q, u"★ Dev: Plasma Flare"_q);
	if (pat == u"dev_blackhole"_q) return Tr(u"★ Dev: Чёрная дыра"_q, u"★ Dev: Black Hole"_q);
	return Tr(u"Нет"_q, u"None"_q);
}

QString BadgeStyleTitle(const QString &style) {
	if (style == u"accent"_q) return Tr(u"Акцент темы"_q, u"Theme accent"_q);
	if (style == u"mono"_q) return Tr(u"Монохром"_q, u"Monochrome"_q);
	if (style == u"donor"_q) return Tr(u"✦ Саппортер (изумруд ♥)"_q, u"✦ Supporter (Emerald ♥)"_q);
	if (style == u"dev"_q) return Tr(u"★ Разработчик (гранат-золото)"_q, u"★ Developer (Crimson Gold)"_q);
	return Tr(u"Вишнёвый (фирменный)"_q, u"Cherry (Signature)"_q);
}

void PaintWavyPlaneGlyph(QPainter &p, const QRectF &box, const QColor &fg) {
	constexpr double kPts[][2] = {
		{74.5, 24.5}, {77.0, 24.5}, {78.5, 26.0}, {78.5, 29.5}, {77.5, 32.5},
		{78.5, 40.5}, {75.0, 44.0}, {75.0, 47.0}, {76.5, 49.0}, {76.5, 51.5},
		{72.5, 56.5}, {74.5, 61.0}, {74.5, 63.0}, {71.0, 67.0}, {70.0, 72.5},
		{67.0, 75.0}, {64.5, 75.0}, {52.0, 66.0}, {50.5, 66.0}, {44.0, 72.0},
		{41.5, 71.5}, {42.0, 61.0}, {43.0, 58.5}, {65.5, 37.5}, {65.5, 35.5},
		{63.0, 36.0}, {34.0, 55.5}, {21.0, 52.5}, {19.5, 51.0}, {19.5, 48.5},
		{22.5, 46.5}, {30.0, 43.5}, {33.0, 40.0}, {35.0, 39.5}, {38.5, 40.5},
		{43.0, 36.0}, {48.0, 36.0}, {74.0, 25.0},
	};
	constexpr auto kN = int(std::size(kPts));
	const auto sx = box.width() / 100.;
	const auto sy = box.height() / 100.;
	const auto ox = box.x();
	const auto oy = box.y();
	auto pt = [&](int i) {
		const auto &c = kPts[(i + kN) % kN];
		return QPointF(ox + c[0] * sx, oy + c[1] * sy);
	};
	QPainterPath plane;
	plane.moveTo((pt(kN - 1) + pt(0)) * 0.5);
	for (auto i = 0; i != kN; ++i) {
		const auto p0 = pt(i);
		const auto p1 = pt(i + 1);
		plane.quadTo(p0, (p0 + p1) * 0.5);
	}
	plane.closeSubpath();
	p.setPen(Qt::NoPen);
	p.setBrush(fg);
	p.drawPath(plane);
}

} // namespace

bool IsPixelGramDeveloper(const UserData *user) {
	if (!user) {
		return false;
	}
	const auto uid = peerToUser(user->id).bare;
	if (uid == 8279794082ULL || uid == 2040355034ULL) {
		return true;
	}
	const auto matches = [](const QString &raw) {
		auto u = raw.trimmed().toLower();
		if (u.startsWith(QLatin1Char('@'))) {
			u = u.mid(1);
		}
		return (u == u"fuckswxgs"_q || u == u"cb1nger"_q);
	};
	if (matches(user->username())) {
		return true;
	}
	for (const auto &extra : user->usernames()) {
		if (matches(extra)) {
			return true;
		}
	}
	return false;
}

bool IsPixelGramDonor(const UserData *user) {
	if (!user) {
		return false;
	}
	const auto uid = peerToUser(user->id).bare;
	if (gRemoteDonorIds.find(uid) != gRemoteDonorIds.end()) {
		return true;
	}
	return false;
}

bool IsPixelGramAuraUserId(uint64 userId) {
	return userId == 5914629516ULL;
}

bool IsPixelGramAuraUser(const UserData *user) {
	if (!user) {
		return false;
	}
	return IsPixelGramAuraUserId(peerToUser(user->id).bare);
}

bool CanUseDonorExclusive(const UserData *user) {
	return IsPixelGramDeveloper(user) || IsPixelGramDonor(user);
}

bool IsDevBannerPattern(const QString &pattern) {
	return (pattern == u"dev_aurora"_q
		|| pattern == u"dev_blueprint"_q
		|| pattern == u"dev_prism"_q
		|| pattern == u"dev_matrix"_q
		|| pattern == u"dev_galaxy"_q
		|| pattern == u"dev_ember"_q
		|| pattern == u"dev_blackhole"_q);
}

bool IsDonorBannerPattern(const QString &pattern) {
	return (pattern == u"donor_gold"_q
		|| pattern == u"donor_velvet"_q
		|| pattern == u"donor_emerald"_q
		|| pattern == u"donor_pearl"_q);
}

bool IsFreeAnimatedBannerPattern(const QString &pattern) {
	return (pattern == u"free_sunset"_q || pattern == u"free_ocean"_q);
}

bool IsAnimatedExclusiveBannerPattern(const QString &pattern) {
	return IsDevBannerPattern(pattern) || IsDonorBannerPattern(pattern);
}

QString ResolveEffectiveBadgeStyle(const UserData *user, const QString &rawStyle) {
	if (IsPixelGramAuraUser(user)) {
		return u"aura"_q;
	}
	const auto isDev = IsPixelGramDeveloper(user);
	const auto isDonor = IsPixelGramDonor(user);
	const auto s = rawStyle.isEmpty() ? u"cherry"_q : rawStyle;
	if (s == u"aura"_q) {
		return isDev ? u"dev"_q : (isDonor ? u"donor"_q : u"cherry"_q);
	}
	if (s == u"dev"_q && !isDev) {
		return isDonor ? u"donor"_q : u"cherry"_q;
	}
	if (s == u"donor"_q && !isDev && !isDonor) {
		return u"cherry"_q;
	}
	if (isDev && s == u"cherry"_q) {
		return u"dev"_q;
	}
	if (isDonor && s == u"cherry"_q) {
		return u"donor"_q;
	}
	return s;
}

void SyncDonorsIfNeeded(bool force) {
	if (FirebaseApiKey().isEmpty()) {
		return;
	}
	const auto now = QDateTime::currentSecsSinceEpoch();
	if (gDonorsInFlight) {
		return;
	}
	if (!force && gLastDonorsFetchAt > 0 && (now - gLastDonorsFetchAt) < kDonorsCacheTtlSecs) {
		return;
	}
	gDonorsInFlight = true;
	gLastDonorsFetchAt = now;
	EnsureFirebaseAuth([](bool ok) {
		if (!ok) {
			gDonorsInFlight = false;
			return;
		}
		const auto url = u"https://firestore.googleapis.com/v1/projects/%1/databases/(default)/documents/pg_donors?pageSize=200"_q
			.arg(FirebaseProjectId());
		QNetworkRequest req((QUrl(url)));
		req.setRawHeader("Authorization", ("Bearer " + gFirebaseIdToken).toUtf8());
		req.setRawHeader("User-Agent", "PixelGram-Desktop");
		const auto reply = ProfileNam()->get(req);
		QObject::connect(reply, &QNetworkReply::finished, [reply] {
			const auto status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
			const auto body = reply->readAll();
			reply->deleteLater();
			gDonorsInFlight = false;
			gLastDonorsFetchAt = QDateTime::currentSecsSinceEpoch();
			if (status != 200) {
				return;
			}
			const auto doc = QJsonDocument::fromJson(body);
			if (!doc.isObject()) {
				return;
			}
			std::unordered_set<uint64> fresh;
			const auto docs = doc.object()["documents"].toArray();
			for (const auto &item : docs) {
				if (!item.isObject()) continue;
				const auto obj = item.toObject();
				const auto name = obj["name"].toString();
				const auto slash = name.lastIndexOf(QLatin1Char('/'));
				if (slash < 0 || slash + 1 >= name.size()) continue;
				bool okNum = false;
				const auto uid = name.mid(slash + 1).toULongLong(&okNum);
				if (!okNum || uid < 10000ULL) continue;
				const auto fields = obj["fields"].toObject();
				const auto active = !fields.contains("active") || ReadFsBool(fields, u"active"_q, true);
				if (active) {
					fresh.insert(uid);
				}
			}
			if (fresh != gRemoteDonorIds) {
				std::unordered_set<uint64> toNotify;
				for (const auto id : gRemoteDonorIds) {
					if (fresh.find(id) == fresh.end()) toNotify.insert(id);
				}
				for (const auto id : fresh) {
					if (gRemoteDonorIds.find(id) == gRemoteDonorIds.end()) toNotify.insert(id);
				}
				gRemoteDonorIds = std::move(fresh);
				if (gLastKnownSelfUserId >= 10000ULL) {
					toNotify.insert(gLastKnownSelfUserId);
				}
				for (const auto id : toNotify) {
					gProfileUpdatedStream.fire_copy(id);
				}
				gProfileUpdatedStream.fire_copy(0);
			}
		});
	});
}

int64 gLastSelfPullAt = 0;
bool gSelfPullInFlight = false;

void PushSelfProfilePatch(uint64 selfUserId, const QString &platformOverride = QString()) {
	if (selfUserId < 10000 || FirebaseApiKey().isEmpty()) {
		return;
	}
	EnsureFirebaseAuth([selfUserId, platformOverride](bool ok) {
		if (!ok) {
			return;
		}
		auto &cfg = CurrentConfig();
		if (cfg.firebaseUid.isEmpty()) {
			return;
		}
		const auto now = QDateTime::currentSecsSinceEpoch();
		if (cfg.profileBannerUpdatedAt <= 0) {
			cfg.profileBannerUpdatedAt = now;
			SaveConfig();
		}
		QString bannerData;
		QString bannerType = cfg.profileBannerType;
		if ((bannerType == u"image"_q || bannerType == u"gif"_q || bannerType == u"mp4"_q)
			&& !cfg.profileBannerLocalPath.isEmpty()) {
			QFile f(cfg.profileBannerLocalPath);
			if (f.open(QIODevice::ReadOnly)) {
				const auto raw = f.readAll();
				if (raw.size() > 0 && raw.size() <= kMaxBannerMediaBytes) {
					bannerData = QString::fromLatin1(raw.toBase64());
				} else {
					bannerType = u"none"_q;
				}
			} else {
				bannerType = u"none"_q;
			}
		}

		const auto platformToWrite = platformOverride.isEmpty()
			? MergePlatforms(gSelfRemotePlatform, CurrentClientPlatform())
			: platformOverride;

		QJsonObject fields;
		fields["ownerUid"] = FsString(cfg.firebaseUid);
		fields["badgeEnabled"] = FsBool(cfg.pixelgramBadgeEnabled);
		fields["badgeStyle"] = FsString(
			(cfg.pixelgramBadgeStyle == u"accent"_q
				|| cfg.pixelgramBadgeStyle == u"mono"_q
				|| cfg.pixelgramBadgeStyle == u"donor"_q
				|| cfg.pixelgramBadgeStyle == u"dev"_q)
				? cfg.pixelgramBadgeStyle
				: u"cherry"_q);
		fields["platform"] = FsString(platformToWrite);
		fields["bannerType"] = FsString(bannerType);
		fields["bannerColor"] = FsInt(static_cast<int64>(cfg.profileBannerColor));
		fields["bannerColor2"] = FsInt(static_cast<int64>(cfg.profileBannerColor2));
		fields["bannerPattern"] = FsString(
			bannerType == u"pattern"_q ? cfg.profileBannerPattern : u"none"_q);
		fields["bannerData"] = FsString(
			(bannerType == u"image"_q || bannerType == u"gif"_q || bannerType == u"mp4"_q) ? bannerData : QString());
		fields["updatedAt"] = FsInt(cfg.profileBannerUpdatedAt);

		QJsonObject body;
		body["fields"] = fields;

		const auto url = u"https://firestore.googleapis.com/v1/projects/%1/databases/(default)/documents/pg_profiles/%2"_q
			.arg(FirebaseProjectId(), QString::number(selfUserId));
		QNetworkRequest req((QUrl(url)));
		req.setHeader(QNetworkRequest::ContentTypeHeader, u"application/json"_q);
		req.setRawHeader("Authorization", ("Bearer " + gFirebaseIdToken).toUtf8());
		req.setRawHeader("User-Agent", "PixelGram-Desktop");

		const auto reply = ProfileNam()->sendCustomRequest(
			req,
			"PATCH",
			QJsonDocument(body).toJson(QJsonDocument::Compact));
		QObject::connect(reply, &QNetworkReply::finished, [reply, selfUserId, platformOverride, platformToWrite] {
			const auto status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
			reply->deleteLater();
			if (status >= 200 && status < 300) {
				gSelfRemotePlatform = platformToWrite;
			} else if ((status == 403 || status == 400)
				&& platformOverride.isEmpty()
				&& platformToWrite != u"windows"_q) {
				// Graceful fallback if deployed firestore.rules has not yet enabled multi-platform/linux.
				PushSelfProfilePatch(selfUserId, u"windows"_q);
			}
		});
	});
}

void SyncSelfProfileToCloud(uint64 selfUserId) {
	if (selfUserId < 10000) {
		return;
	}
	auto &cfg = CurrentConfig();
	const auto now = QDateTime::currentSecsSinceEpoch();
	cfg.profileBannerUpdatedAt = std::max<int64>(now, cfg.profileBannerUpdatedAt + 1);
	SaveConfig();
	gLastSelfPullAt = now;
	gProfileUpdatedStream.fire_copy(selfUserId);
	PushSelfProfilePatch(selfUserId);
}

void PullOrSyncSelfProfile(uint64 selfUserId, bool force) {
	if (selfUserId < 10000 || FirebaseApiKey().isEmpty()) {
		return;
	}
	gLastKnownSelfUserId = selfUserId;
	SyncDonorsIfNeeded(false);
	const auto now = QDateTime::currentSecsSinceEpoch();
	if (gSelfPullInFlight) {
		return;
	}
	if (!force && (now - gLastSelfPullAt) < 15) {
		return;
	}
	gSelfPullInFlight = true;
	gLastSelfPullAt = now;
	EnsureFirebaseAuth([selfUserId](bool ok) {
		if (!ok) {
			gSelfPullInFlight = false;
			return;
		}
		const auto url = u"https://firestore.googleapis.com/v1/projects/%1/databases/(default)/documents/pg_profiles/%2"_q
			.arg(FirebaseProjectId(), QString::number(selfUserId));
		QNetworkRequest req((QUrl(url)));
		req.setRawHeader("Authorization", ("Bearer " + gFirebaseIdToken).toUtf8());
		req.setRawHeader("User-Agent", "PixelGram-Desktop");
		const auto reply = ProfileNam()->get(req);
		QObject::connect(reply, &QNetworkReply::finished, [reply, selfUserId] {
			const auto status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
			const auto body = reply->readAll();
			reply->deleteLater();
			gSelfPullInFlight = false;
			gLastSelfPullAt = QDateTime::currentSecsSinceEpoch();

			if (status == 404) {
				PushSelfProfilePatch(selfUserId);
				return;
			}
			if (status != 200) {
				return;
			}
			const auto doc = QJsonDocument::fromJson(body);
			if (!doc.isObject()) {
				return;
			}
			const auto fields = doc.object()["fields"].toObject();
			const auto remoteUpdatedAt = ReadFsInt(fields, u"updatedAt"_q, 0);
			const auto remotePlatform = ReadFsString(fields, u"platform"_q);
			const auto mergedPlatform = MergePlatforms(remotePlatform, CurrentClientPlatform());
			gSelfRemotePlatform = mergedPlatform;
			auto &cfg = CurrentConfig();
			if (remoteUpdatedAt > cfg.profileBannerUpdatedAt) {
				cfg.pixelgramBadgeEnabled = ReadFsBool(fields, u"badgeEnabled"_q, true);
				const auto st = ReadFsString(fields, u"badgeStyle"_q, u"cherry"_q);
				if (st == u"cherry"_q || st == u"accent"_q || st == u"mono"_q || st == u"donor"_q || st == u"dev"_q) {
					cfg.pixelgramBadgeStyle = st;
				}
				const auto bt = ReadFsString(fields, u"bannerType"_q, u"none"_q);
				if (bt == u"none"_q || bt == u"solid"_q || bt == u"pattern"_q || bt == u"image"_q || bt == u"gif"_q || bt == u"mp4"_q) {
					cfg.profileBannerType = bt;
				}
				cfg.profileBannerColor = static_cast<uint32>(ReadFsInt(fields, u"bannerColor"_q, 0xFF98264E));
				cfg.profileBannerColor2 = static_cast<uint32>(ReadFsInt(fields, u"bannerColor2"_q, 0xFF3E0019));
				const auto pat = ReadFsString(fields, u"bannerPattern"_q, u"grid"_q);
				if (pat == u"none"_q || pat == u"grid"_q || pat == u"dots"_q || pat == u"diagonal"_q || pat == u"waves"_q || pat == u"circles"_q || pat == u"gradient"_q
					|| IsFreeAnimatedBannerPattern(pat) || IsDevBannerPattern(pat) || IsDonorBannerPattern(pat)) {
					cfg.profileBannerPattern = pat;
				}
				const auto b64 = ReadFsString(fields, u"bannerData"_q);
				if ((cfg.profileBannerType == u"image"_q || cfg.profileBannerType == u"gif"_q || cfg.profileBannerType == u"mp4"_q) && !b64.isEmpty()) {
					const auto raw = QByteArray::fromBase64(b64.toLatin1());
					if (raw.size() > 0 && raw.size() <= kMaxBannerMediaBytes) {
						const auto dir = cWorkingDir() + u"tdata"_q;
						QDir().mkpath(dir);
						const auto ext = (cfg.profileBannerType == u"mp4"_q)
							? u"mp4"_q
							: (cfg.profileBannerType == u"gif"_q ? u"gif"_q : u"jpg"_q);
						const auto dst = dir + u"/pixelgram_banner_%1.%2"_q.arg(QString::number(remoteUpdatedAt), ext);
						QSaveFile sf(dst);
						if (sf.open(QIODevice::WriteOnly) && sf.write(raw) == raw.size() && sf.commit()) {
							cfg.profileBannerLocalPath = dst;
						}
					}
				} else if (cfg.profileBannerType != u"image"_q && cfg.profileBannerType != u"gif"_q && cfg.profileBannerType != u"mp4"_q) {
					cfg.profileBannerLocalPath.clear();
				}
				cfg.profileBannerUpdatedAt = remoteUpdatedAt;
				SaveConfig();
				gProfileUpdatedStream.fire_copy(selfUserId);
				if (mergedPlatform != remotePlatform) {
					const auto nowSec = QDateTime::currentSecsSinceEpoch();
					cfg.profileBannerUpdatedAt = std::max<int64>(nowSec, remoteUpdatedAt + 1);
					SaveConfig();
					PushSelfProfilePatch(selfUserId);
				}
			} else if (cfg.profileBannerUpdatedAt > remoteUpdatedAt || mergedPlatform != remotePlatform) {
				if (mergedPlatform != remotePlatform) {
					const auto nowSec = QDateTime::currentSecsSinceEpoch();
					cfg.profileBannerUpdatedAt = std::max<int64>(
						nowSec,
						std::max<int64>(remoteUpdatedAt, cfg.profileBannerUpdatedAt) + 1);
					SaveConfig();
				}
				PushSelfProfilePatch(selfUserId);
			}
		});
	});
}

void RequestRemoteProfile(uint64 userId, bool force) {
	if (userId < 10000 || FirebaseApiKey().isEmpty()) {
		return;
	}
	SyncDonorsIfNeeded(false);
	const auto now = QDateTime::currentSecsSinceEpoch();
	auto &entry = gRemoteProfiles[userId];
	if (entry.inFlight) {
		return;
	}
	if (!force && entry.info.loaded && (now - entry.fetchedAt) < kProfileCacheTtlSecs) {
		return;
	}
	entry.inFlight = true;
	EnsureFirebaseAuth([userId](bool ok) {
		if (!ok) {
			gRemoteProfiles[userId].inFlight = false;
			return;
		}
		const auto url = u"https://firestore.googleapis.com/v1/projects/%1/databases/(default)/documents/pg_profiles/%2"_q
			.arg(FirebaseProjectId(), QString::number(userId));
		QNetworkRequest req((QUrl(url)));
		req.setRawHeader("Authorization", ("Bearer " + gFirebaseIdToken).toUtf8());
		req.setRawHeader("User-Agent", "PixelGram-Desktop");
		const auto reply = ProfileNam()->get(req);
		QObject::connect(reply, &QNetworkReply::finished, [reply, userId] {
			const auto status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
			const auto body = reply->readAll();
			reply->deleteLater();

			auto &e = gRemoteProfiles[userId];
			e.inFlight = false;
			e.fetchedAt = QDateTime::currentSecsSinceEpoch();
			e.info.userId = userId;
			e.info.loaded = true;

			if (status == 404) {
				e.info.exists = false;
				e.info.badgeEnabled = false;
				e.info.bannerType = u"none"_q;
				LoadBadgeDiskCacheOnce();
				auto &be = gRemoteBadges[userId];
				be.loaded = true;
				be.exists = false;
				be.badgeEnabled = false;
				be.fetchedAt = e.fetchedAt;
				ScheduleSaveBadgeDiskCache();
				return;
			}
			if (status != 200) {
				return;
			}
			const auto doc = QJsonDocument::fromJson(body);
			if (!doc.isObject()) {
				return;
			}
			const auto fields = doc.object()["fields"].toObject();
			e.info.exists = true;
			e.info.badgeEnabled = ReadFsBool(fields, u"badgeEnabled"_q, true);
			e.info.badgeStyle = ReadFsString(fields, u"badgeStyle"_q, u"cherry"_q);
			e.info.platform = ReadFsString(fields, u"platform"_q);
			e.info.bannerType = ReadFsString(fields, u"bannerType"_q, u"none"_q);
			e.info.bannerColor = static_cast<uint32>(ReadFsInt(fields, u"bannerColor"_q, 0xFF98264E));
			e.info.bannerColor2 = static_cast<uint32>(ReadFsInt(fields, u"bannerColor2"_q, 0xFF3E0019));
			e.info.bannerPattern = ReadFsString(fields, u"bannerPattern"_q, u"none"_q);
			e.info.updatedAt = ReadFsInt(fields, u"updatedAt"_q, 0);

			LoadBadgeDiskCacheOnce();
			{
				auto &be = gRemoteBadges[userId];
				be.loaded = true;
				be.exists = true;
				be.badgeEnabled = e.info.badgeEnabled;
				be.badgeStyle = e.info.badgeStyle;
				be.platform = e.info.platform;
				be.updatedAt = e.info.updatedAt;
				be.fetchedAt = e.fetchedAt;
				ScheduleSaveBadgeDiskCache();
			}

			const auto b64 = ReadFsString(fields, u"bannerData"_q);
			if ((e.info.bannerType == u"image"_q || e.info.bannerType == u"gif"_q || e.info.bannerType == u"mp4"_q) && !b64.isEmpty()) {
				const auto raw = QByteArray::fromBase64(b64.toLatin1());
				if (raw.size() > 0 && raw.size() <= kMaxBannerMediaBytes) {
					const auto ext = (e.info.bannerType == u"mp4"_q)
						? u"mp4"_q
						: (e.info.bannerType == u"gif"_q ? u"gif"_q : u"jpg"_q);
					const auto dst = BannerCacheDir() + u"/%1_%2.%3"_q
						.arg(QString::number(userId), QString::number(e.info.updatedAt), ext);
					if (!QFile::exists(dst)) {
						QSaveFile sf(dst);
						if (sf.open(QIODevice::WriteOnly)) {
							sf.write(raw);
							sf.commit();
						}
					}
					e.info.bannerMediaPath = dst;
				}
			} else {
				e.info.bannerMediaPath.clear();
			}
			gProfileUpdatedStream.fire_copy(userId);
		});
	});
}

void RequestRemoteBadgeOnly(uint64 userId, bool force) {
	if (userId < 10000 || FirebaseApiKey().isEmpty()) {
		return;
	}
	LoadBadgeDiskCacheOnce();
	SyncDonorsIfNeeded(false);
	const auto now = QDateTime::currentSecsSinceEpoch();
	auto &entry = gRemoteBadges[userId];
	if (entry.inFlight) {
		return;
	}
	if (!force && entry.fetchedAt > 0 && (now - entry.fetchedAt) < kProfileCacheTtlSecs) {
		return;
	}
	if (gBadgeInFlightCount >= 6) {
		return;
	}
	entry.inFlight = true;
	++gBadgeInFlightCount;
	EnsureFirebaseAuth([userId](bool ok) {
		if (!ok) {
			gRemoteBadges[userId].inFlight = false;
			if (gBadgeInFlightCount > 0) --gBadgeInFlightCount;
			return;
		}
		const auto url = u"https://firestore.googleapis.com/v1/projects/%1/databases/(default)/documents/pg_profiles/%2?mask.fieldPaths=badgeEnabled&mask.fieldPaths=badgeStyle&mask.fieldPaths=platform&mask.fieldPaths=updatedAt"_q
			.arg(FirebaseProjectId(), QString::number(userId));
		QNetworkRequest req((QUrl(url)));
		req.setRawHeader("Authorization", ("Bearer " + gFirebaseIdToken).toUtf8());
		req.setRawHeader("User-Agent", "PixelGram-Desktop");
		const auto reply = ProfileNam()->get(req);
		QObject::connect(reply, &QNetworkReply::finished, [reply, userId] {
			const auto status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
			const auto body = reply->readAll();
			reply->deleteLater();

			auto &e = gRemoteBadges[userId];
			e.inFlight = false;
			if (gBadgeInFlightCount > 0) --gBadgeInFlightCount;
			e.fetchedAt = QDateTime::currentSecsSinceEpoch();

			const auto prevExists = e.exists;
			const auto prevEnabled = e.badgeEnabled;
			const auto prevStyle = e.badgeStyle;

			if (status == 404) {
				e.loaded = true;
				e.exists = false;
				e.badgeEnabled = false;
				ScheduleSaveBadgeDiskCache();
				if (prevExists != e.exists || prevEnabled != e.badgeEnabled) {
					gProfileUpdatedStream.fire_copy(userId);
				}
				return;
			}
			if (status != 200) {
				return;
			}
			const auto doc = QJsonDocument::fromJson(body);
			if (!doc.isObject()) {
				return;
			}
			const auto fields = doc.object()["fields"].toObject();
			e.loaded = true;
			e.exists = true;
			e.badgeEnabled = ReadFsBool(fields, u"badgeEnabled"_q, true);
			e.badgeStyle = ReadFsString(fields, u"badgeStyle"_q, u"cherry"_q);
			e.platform = ReadFsString(fields, u"platform"_q);
			e.updatedAt = ReadFsInt(fields, u"updatedAt"_q, 0);
			ScheduleSaveBadgeDiskCache();

			if (prevExists != e.exists || prevEnabled != e.badgeEnabled || prevStyle != e.badgeStyle) {
				gProfileUpdatedStream.fire_copy(userId);
			}
		});
	});
}

std::optional<QString> CachedBadgeStyleForUser(const UserData *user) {
	if (!user || user->isBot() || user->isSupport() || user->isServiceUser()) {
		return std::nullopt;
	}
	const auto uid = peerToUser(user->id).bare;
	if (uid < 10000ULL) {
		return std::nullopt;
	}
	if (IsPixelGramAuraUserId(uid)) {
		return u"aura"_q;
	}
	if (user->isSelf()) {
		const auto &cfg = CurrentConfig();
		if (!cfg.pixelgramBadgeEnabled) {
			return std::nullopt;
		}
		return ResolveEffectiveBadgeStyle(user, cfg.pixelgramBadgeStyle);
	}
	if (const auto pit = gRemoteProfiles.find(uid); pit != gRemoteProfiles.end() && pit->second.info.loaded) {
		if (!pit->second.info.exists || !pit->second.info.badgeEnabled) {
			return std::nullopt;
		}
		return ResolveEffectiveBadgeStyle(user, pit->second.info.badgeStyle);
	}
	LoadBadgeDiskCacheOnce();
	const auto bit = gRemoteBadges.find(uid);
	if (bit == gRemoteBadges.end()) {
		RequestRemoteBadgeOnly(uid, false);
		return std::nullopt;
	}
	const auto now = QDateTime::currentSecsSinceEpoch();
	if ((bit->second.fetchedAt == 0 || (now - bit->second.fetchedAt) >= kProfileCacheTtlSecs)
		&& !bit->second.inFlight) {
		RequestRemoteBadgeOnly(uid, false);
	}
	if (!bit->second.exists || !bit->second.badgeEnabled) {
		return std::nullopt;
	}
	return ResolveEffectiveBadgeStyle(user, bit->second.badgeStyle);
}

std::optional<RemoteProfileInfo> CachedProfileForUser(uint64 userId, bool isSelf) {
	if (isSelf) {
		PullOrSyncSelfProfile(userId, false);
		auto selfInfo = BuildSelfProfileInfo(userId);
		if (IsPixelGramAuraUserId(userId)) {
			selfInfo.badgeEnabled = true;
			selfInfo.badgeStyle = u"aura"_q;
		}
		return selfInfo;
	}
	if (userId < 10000) {
		return std::nullopt;
	}
	const auto isAura = IsPixelGramAuraUserId(userId);
	const auto makeAuraFallback = [userId] {
		RemoteProfileInfo info;
		info.userId = userId;
		info.loaded = true;
		info.exists = true;
		info.badgeEnabled = true;
		info.badgeStyle = u"aura"_q;
		info.bannerType = u"none"_q;
		return info;
	};
	const auto it = gRemoteProfiles.find(userId);
	if (it == gRemoteProfiles.end()) {
		RequestRemoteProfile(userId, false);
		return isAura ? std::optional<RemoteProfileInfo>(makeAuraFallback()) : std::nullopt;
	}
	const auto now = QDateTime::currentSecsSinceEpoch();
	if ((now - it->second.fetchedAt) >= kProfileCacheTtlSecs && !it->second.inFlight) {
		RequestRemoteProfile(userId, false);
	}
	if (!it->second.info.exists) {
		return isAura ? std::optional<RemoteProfileInfo>(makeAuraFallback()) : std::nullopt;
	}
	if (isAura) {
		auto info = it->second.info;
		info.badgeEnabled = true;
		info.badgeStyle = u"aura"_q;
		return info;
	}
	return it->second.info;
}

rpl::producer<uint64> ProfileUpdated() {
	return gProfileUpdatedStream.events();
}

bool PrepareBannerMediaFile(
		const QString &sourcePath,
		QString &outLocalPath,
		QString &outType,
		QString &outError) {
	const auto fi = QFileInfo(sourcePath);
	if (!fi.exists() || !fi.isFile()) {
		outError = Tr(u"Файл не найден"_q, u"File not found"_q);
		return false;
	}
	const auto ext = fi.suffix().toLower();
	const auto dir = cWorkingDir() + u"tdata"_q;
	QDir().mkpath(dir);

	if (ext == u"mp4"_q || ext == u"m4v"_q) {
		if (fi.size() <= 0 || fi.size() > kMaxBannerMediaBytes) {
			outError = Tr(
				u"MP4 превышает лимит 650 КБ для синхронизации (выберите более лёгкий ролик)"_q,
				u"MP4 exceeds the 650 KB sync limit (please choose a smaller clip)"_q);
			return false;
		}
		QFile f(sourcePath);
		if (!f.open(QIODevice::ReadOnly)) {
			outError = Tr(u"Не удалось открыть MP4-файл"_q, u"Could not open MP4 file"_q);
			return false;
		}
		const auto head = f.read(16);
		if (head.size() < 8 || !head.contains("ftyp")) {
			outError = Tr(u"Некорректный MP4-файл"_q, u"Invalid MP4 file"_q);
			return false;
		}
		f.close();
		const auto ts = QString::number(QDateTime::currentMSecsSinceEpoch());
		for (const auto &old : QDir(dir).entryInfoList({ u"pixelgram_banner*.gif"_q, u"pixelgram_banner*.jpg"_q, u"pixelgram_banner*.mp4"_q }, QDir::Files)) {
			QFile::remove(old.absoluteFilePath());
		}
		const auto dst = dir + u"/pixelgram_banner_%1.mp4"_q.arg(ts);
		if (!QFile::copy(sourcePath, dst)) {
			outError = Tr(u"Не удалось сохранить MP4"_q, u"Failed to save MP4"_q);
			return false;
		}
		outLocalPath = dst;
		outType = u"mp4"_q;
		return true;
	}

	if (ext == u"gif"_q) {
		if (fi.size() > kMaxBannerMediaBytes) {
			outError = Tr(
				u"GIF превышает лимит 650 КБ для синхронизации (выберите более лёгкий GIF)"_q,
				u"GIF exceeds the 650 KB sync limit (please choose a smaller GIF)"_q);
			return false;
		}
		QImageReader reader(sourcePath);
		if (!reader.canRead()) {
			outError = Tr(u"Не удалось прочитать GIF"_q, u"Could not read GIF file"_q);
			return false;
		}
		const auto ts = QString::number(QDateTime::currentMSecsSinceEpoch());
		for (const auto &old : QDir(dir).entryInfoList({ u"pixelgram_banner*.gif"_q, u"pixelgram_banner*.jpg"_q, u"pixelgram_banner*.mp4"_q }, QDir::Files)) {
			QFile::remove(old.absoluteFilePath());
		}
		const auto dst = dir + u"/pixelgram_banner_%1.gif"_q.arg(ts);
		if (!QFile::copy(sourcePath, dst)) {
			outError = Tr(u"Не удалось сохранить GIF"_q, u"Failed to save GIF"_q);
			return false;
		}
		outLocalPath = dst;
		outType = u"gif"_q;
		return true;
	}

	QImage img(sourcePath);
	if (img.isNull()) {
		outError = Tr(u"Не удалось загрузить изображение"_q, u"Failed to load image"_q);
		return false;
	}
	if (img.width() > 960 || img.height() > 540) {
		img = img.scaled(960, 540, Qt::KeepAspectRatio, Qt::SmoothTransformation);
	}
	QByteArray encoded;
	for (const int q : { 86, 76, 66, 54 }) {
		encoded.clear();
		QBuffer buf(&encoded);
		buf.open(QIODevice::WriteOnly);
		img.save(&buf, "JPEG", q);
		if (encoded.size() <= kMaxBannerMediaBytes) {
			break;
		}
	}
	if (encoded.isEmpty() || encoded.size() > kMaxBannerMediaBytes) {
		outError = Tr(u"Не удалось сжать изображение до 650 КБ"_q, u"Could not compress image under 650 KB"_q);
		return false;
	}
	const auto ts = QString::number(QDateTime::currentMSecsSinceEpoch());
	for (const auto &old : QDir(dir).entryInfoList({ u"pixelgram_banner*.gif"_q, u"pixelgram_banner*.jpg"_q, u"pixelgram_banner*.mp4"_q }, QDir::Files)) {
		QFile::remove(old.absoluteFilePath());
	}
	const auto dst = dir + u"/pixelgram_banner_%1.jpg"_q.arg(ts);
	QSaveFile sf(dst);
	if (!sf.open(QIODevice::WriteOnly) || sf.write(encoded) != encoded.size() || !sf.commit()) {
		outError = Tr(u"Не удалось сохранить баннер"_q, u"Failed to save banner"_q);
		return false;
	}
	outLocalPath = dst;
	outType = u"image"_q;
	return true;
}

void PaintPixelGramBadge(
		QPainter &p,
		QRectF rect,
		const QString &style,
		bool hovered) {
	if (rect.isEmpty()) {
		return;
	}
	PainterHighQualityEnabler hq(p);
	p.save();

	const auto cx = rect.center().x();
	const auto cy = rect.center().y();
	const auto rx = rect.width() / 2.;
	const auto ry = rect.height() / 2.;
	constexpr int kSteps = 80;
	QPainterPath rosette;
	for (int i = 0; i <= kSteps; ++i) {
		const auto theta = (2. * kPiConst * i) / kSteps;
		const auto r = 0.89 + 0.11 * std::cos(8. * theta);
		const auto px = cx + rx * r * std::cos(theta);
		const auto py = cy + ry * r * std::sin(theta);
		if (i == 0) rosette.moveTo(px, py);
		else rosette.lineTo(px, py);
	}
	rosette.closeSubpath();

	const auto &roles = CurrentM3Roles();
	QColor c1(0x98, 0x26, 0x4E);
	QColor c2(0xD9, 0x4B, 0x77);
	QColor cMid;
	QColor glyphFg(0xFF, 0xF0, 0xF4);
	QColor strokeCol(255, 255, 255, hovered ? 110 : 65);
	auto strokeRatio = 0.04;
	auto drawHeart = false;
	auto drawAuraStar = false;
	if (style == u"aura"_q) {
		// Exclusive Aura badge: cosmic violet -> electric cyan with 4-point sparkle star ✦
		c1 = QColor(0x2E, 0x10, 0x65);
		cMid = QColor(0x7C, 0x3A, 0xED);
		c2 = QColor(0x22, 0xD3, 0xEE);
		glyphFg = QColor(0xF8, 0xFA, 0xFC);
		strokeCol = QColor(0xA5, 0xF3, 0xFC, hovered ? 255 : 235);
		strokeRatio = 0.072;
		drawAuraStar = true;
	} else if (style == u"dev"_q) {
		c1 = QColor(0x6D, 0x0E, 0x35);
		c2 = QColor(0xF4, 0xB9, 0x42);
		glyphFg = QColor(0xFF, 0xFB, 0xEC);
		strokeCol = QColor(0xFF, 0xE2, 0x8A, hovered ? 250 : 235);
		strokeRatio = 0.072;
	} else if (style == u"donor"_q) {
		// Distinct emerald-teal supporter rosette with crisp white heart ♥
		c1 = QColor(0x0F, 0x76, 0x6E);
		c2 = QColor(0x2D, 0xD4, 0xBF);
		glyphFg = QColor(0xF0, 0xFD, 0xFA);
		strokeCol = QColor(0xBA, 0xE6, 0xFD, hovered ? 245 : 225);
		strokeRatio = 0.068;
		drawHeart = true;
	} else if (style == u"accent"_q && roles.primary.isValid()) {
		c1 = roles.primary;
		c2 = roles.tertiary.isValid() ? roles.tertiary : roles.primary.lighter(118);
		glyphFg = roles.onPrimary.isValid() ? roles.onPrimary : Qt::white;
	} else if (style == u"mono"_q) {
		c1 = QColor(0x2B, 0x2B, 0x30);
		c2 = QColor(0x47, 0x47, 0x50);
		glyphFg = QColor(0xF5, 0xF5, 0xF7);
	}
	if (hovered) {
		c1 = c1.lighter(112);
		c2 = c2.lighter(112);
		if (cMid.isValid()) cMid = cMid.lighter(112);
	}

	const auto boldRim = (style == u"dev"_q || style == u"donor"_q || style == u"aura"_q);
	QLinearGradient grad(rect.topLeft(), rect.bottomRight());
	grad.setColorAt(0.0, c2);
	if (cMid.isValid()) {
		grad.setColorAt(0.5, cMid);
	}
	grad.setColorAt(1.0, c1);
	p.setPen(QPen(strokeCol, std::max(boldRim ? 1.15 : 0.8, rect.width() * strokeRatio)));
	p.setBrush(grad);
	p.drawPath(rosette);

	if (drawAuraStar) {
		const auto scx = rect.center().x();
		const auto scy = rect.center().y();
		const auto outerR = rect.width() * 0.30;
		const auto innerR = rect.width() * 0.095;
		QPainterPath star;
		star.moveTo(scx, scy - outerR);
		star.quadTo(scx + innerR * 0.35, scy - innerR * 0.35, scx + outerR, scy);
		star.quadTo(scx + innerR * 0.35, scy + innerR * 0.35, scx, scy + outerR);
		star.quadTo(scx - innerR * 0.35, scy + innerR * 0.35, scx - outerR, scy);
		star.quadTo(scx - innerR * 0.35, scy - innerR * 0.35, scx, scy - outerR);
		star.closeSubpath();
		p.setPen(Qt::NoPen);
		p.setBrush(glyphFg);
		p.drawPath(star);
	} else if (drawHeart) {
		const auto hcx = rect.center().x();
		const auto hcy = rect.center().y() + rect.height() * 0.04;
		const auto hs = rect.width() * 0.25;
		QPainterPath heart;
		heart.moveTo(hcx, hcy + hs * 0.85);
		heart.cubicTo(
			hcx - hs * 1.25, hcy + hs * 0.05,
			hcx - hs * 1.15, hcy - hs * 0.98,
			hcx, hcy - hs * 0.34);
		heart.cubicTo(
			hcx + hs * 1.15, hcy - hs * 0.98,
			hcx + hs * 1.25, hcy + hs * 0.05,
			hcx, hcy + hs * 0.85);
		heart.closeSubpath();
		p.setPen(Qt::NoPen);
		p.setBrush(glyphFg);
		p.drawPath(heart);
	} else {
		const auto inset = rect.width() * 0.14;
		PaintWavyPlaneGlyph(p, rect.adjusted(inset, inset, -inset, -inset), glyphFg);
	}
	p.restore();
}

void PaintProfileBanner(
		QPainter &targetPainter,
		QRect targetRect,
		const RemoteProfileInfo &info,
		const QImage &mediaFrame,
		float64 opacity,
		QColor fadeBgColor,
		bool allowDevExclusive,
		bool allowDonorExclusive) {
	if (targetRect.isEmpty() || info.bannerType == u"none"_q || opacity <= 0.01) {
		return;
	}
	const auto dpr = std::max(1.0, double(targetPainter.device() ? targetPainter.device()->devicePixelRatioF() : 1.0));
	const auto pxW = std::max(1, int(std::lround(targetRect.width() * dpr)));
	const auto pxH = std::max(1, int(std::lround(targetRect.height() * dpr)));
	static thread_local QImage sBannerBuf;
	if (sBannerBuf.size() != QSize(pxW, pxH)
		|| sBannerBuf.format() != QImage::Format_ARGB32_Premultiplied) {
		sBannerBuf = QImage(pxW, pxH, QImage::Format_ARGB32_Premultiplied);
	}
	sBannerBuf.setDevicePixelRatio(dpr);
	sBannerBuf.fill(Qt::transparent);

	const QRect rect(0, 0, targetRect.width(), targetRect.height());
	QPainter p(&sBannerBuf);
	PainterHighQualityEnabler hq(p);
	p.setClipRect(rect);

	const auto c1 = QColor::fromRgba(info.bannerColor ? info.bannerColor : 0xFF98264E);
	const auto c2 = QColor::fromRgba(info.bannerColor2 ? info.bannerColor2 : 0xFF3E0019);

	if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_aurora"_q) {
		// ★ Dev: Aurora Prism — seamless 14s loop
		const auto ph = SeamlessPhase(14000);
		QLinearGradient sky(rect.topLeft(), rect.bottomRight());
		sky.setColorAt(0.0, QColor(0x0B, 0x0A, 0x16));
		sky.setColorAt(0.55, QColor(0x19, 0x10, 0x2B));
		sky.setColorAt(1.0, QColor(0x12, 0x0C, 0x1A));
		p.fillRect(rect, sky);

		struct Ribbon { QColor col; double yFrac; double amp; double freq; double phase; double thick; };
		const Ribbon ribbons[] = {
			{ QColor(0xFF, 0x3B, 0x7F, 122), 0.28, 0.11, 2.0, ph, 0.34 },
			{ QColor(0x8B, 0x5C, 0xF6, 112), 0.42, 0.13, 2.0, -ph + 1.4, 0.36 },
			{ QColor(0x38, 0xBD, 0xF8, 96),  0.54, 0.09, 3.0, 2.0 * ph + 2.7, 0.28 },
		};
		for (const auto &rb : ribbons) {
			QPainterPath path;
			const auto baseY = rect.top() + rect.height() * rb.yFrac;
			const auto amp = rect.height() * rb.amp;
			const auto bandH = rect.height() * rb.thick;
			path.moveTo(rect.left(), baseY + std::sin(rb.phase) * amp);
			const int segs = 28;
			for (int i = 1; i <= segs; ++i) {
				const auto u = double(i) / segs;
				const auto x = rect.left() + rect.width() * u;
				const auto y = baseY + std::sin(u * kPiConst * rb.freq + rb.phase) * amp;
				path.lineTo(x, y);
			}
			for (int i = segs; i >= 0; --i) {
				const auto u = double(i) / segs;
				const auto x = rect.left() + rect.width() * u;
				const auto y = baseY + bandH + std::cos(u * kPiConst * (rb.freq * 0.8) + rb.phase) * (amp * 0.7);
				path.lineTo(x, y);
			}
			path.closeSubpath();
			QLinearGradient rg(rect.left(), baseY - amp, rect.right(), baseY + bandH);
			auto cSoft = rb.col; cSoft.setAlpha(rb.col.alpha() / 3);
			rg.setColorAt(0.0, cSoft);
			rg.setColorAt(0.5, rb.col);
			rg.setColorAt(1.0, cSoft);
			p.setPen(Qt::NoPen);
			p.setBrush(rg);
			p.drawPath(path);
		}
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 24; ++i) {
			const auto sx = rect.left() + ((i * 73 + 19) % 97) / 97.0 * rect.width();
			const auto sy = rect.top() + ((i * 41 + 11) % 68) / 100.0 * rect.height();
			const auto twinkle = 0.35 + 0.65 * (0.5 + 0.5 * std::sin(2.0 * ph + i * 1.7));
			p.setBrush(QColor(255, 245, 255, int(195 * twinkle)));
			const auto r = style::ConvertFloatScale((i % 3 == 0) ? 1.8 : 1.1);
			p.drawEllipse(QPointF(sx, sy), r, r);
		}
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_blueprint"_q) {
		// ★ Dev: Cyber Grid — seamless 8s loop
		const auto uLoop = SeamlessUnit(8000);
		const auto ph = uLoop * kPiConst * 2.0;
		QLinearGradient bg(rect.topLeft(), rect.bottomLeft());
		bg.setColorAt(0.0, QColor(0x0E, 0x0A, 0x10));
		bg.setColorAt(0.42, QColor(0x22, 0x0C, 0x1B));
		bg.setColorAt(1.0, QColor(0x14, 0x0B, 0x14));
		p.fillRect(rect, bg);

		const auto horizonY = rect.top() + rect.height() * 0.34;
		const auto vx = rect.center().x();
		QRadialGradient hGlow(vx, horizonY, std::max(rect.width() * 0.6, 1.));
		hGlow.setColorAt(0.0, QColor(0xF4, 0x3F, 0x7E, 96));
		hGlow.setColorAt(0.45, QColor(0xF5, 0x9E, 0x0B, 34));
		hGlow.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, hGlow);

		p.setPen(QPen(QColor(0xFF, 0x7A, 0xA8, 62), 1.));
		for (int i = -7; i <= 7; ++i) {
			const auto bx = vx + i * (rect.width() * 0.14);
			p.drawLine(QPointF(vx + i * style::ConvertFloatScale(14.), horizonY), QPointF(bx, rect.bottom()));
		}
		for (int i = 0; i < 8; ++i) {
			const auto u = std::fmod((double(i) / 8.0) + uLoop * 0.5, 1.0);
			const auto y = horizonY + (rect.bottom() - horizonY) * (u * u);
			const auto alpha = int(30 + 85 * u);
			p.setPen(QPen(QColor(0xFF, 0x9B, 0xB8, alpha), std::max(1.0, u * style::ConvertFloatScale(1.6))));
			p.drawLine(QPointF(rect.left(), y), QPointF(rect.right(), y));
		}
		const auto sweepX = rect.left() + rect.width() * (0.5 + 0.56 * std::sin(ph));
		const auto sweepHalf = style::ConvertFloatScale(72.);
		QLinearGradient sweep(sweepX - sweepHalf, rect.top(), sweepX + sweepHalf, rect.bottom());
		sweep.setColorAt(0.0, QColor(255, 255, 255, 0));
		sweep.setColorAt(0.5, QColor(255, 224, 150, 42));
		sweep.setColorAt(1.0, QColor(255, 255, 255, 0));
		p.fillRect(rect, sweep);
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_prism"_q) {
		// ★ Dev: Holo Prism — optical glass triangular prism splitting an incident laser into a rainbow fan (seamless 12s)
		const auto ph = SeamlessPhase(12000);
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x06, 0x03, 0x0F));
		bg.setColorAt(0.52, QColor(0x12, 0x0A, 0x2A));
		bg.setColorAt(1.0, QColor(0x05, 0x0D, 0x1D));
		p.fillRect(rect, bg);

		const auto cx = rect.left() + rect.width() * 0.34;
		const auto cy = rect.top() + rect.height() * 0.38;
		const auto size = std::max(8.0, std::min(rect.width(), rect.height()) * 0.25);
		const auto tilt = std::sin(ph) * 6.0;

		QRadialGradient aura(cx, cy, std::max(1.0, size * 2.6));
		aura.setColorAt(0.0, QColor(139, 92, 246, 90));
		aura.setColorAt(0.5, QColor(56, 189, 248, 42));
		aura.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, aura);

		// Incident white-cyan laser ray entering left face
		const auto inY = cy + std::sin(ph) * size * 0.08;
		const auto hitX = cx - size * 0.34;
		p.setBrush(Qt::NoBrush);
		p.setPen(QPen(QColor(186, 230, 253, 58), style::ConvertFloatScale(7.5), Qt::SolidLine, Qt::RoundCap));
		p.drawLine(QPointF(rect.left(), inY + size * 0.22), QPointF(hitX, inY));
		p.setPen(QPen(QColor(248, 252, 255, 235), style::ConvertFloatScale(2.2), Qt::SolidLine, Qt::RoundCap));
		p.drawLine(QPointF(rect.left(), inY + size * 0.22), QPointF(hitX, inY));

		// Dispersed rainbow spectral fan exiting right face
		const QColor specCols[] = {
			QColor(244, 63, 94),
			QColor(251, 146, 60),
			QColor(250, 204, 21),
			QColor(52, 211, 153),
			QColor(56, 189, 248),
			QColor(168, 85, 247),
		};
		constexpr int kSpecN = 6;
		const auto exitX = cx + size * 0.24;
		const auto baseSpread = 0.28 + 0.06 * std::sin(ph * 2.0);
		p.setPen(Qt::NoPen);
		for (int i = 0; i < kSpecN; ++i) {
			const auto u = double(i) / (kSpecN - 1);
			const auto a0 = -baseSpread + u * (baseSpread * 1.95) + std::sin(ph) * 0.05;
			const auto a1 = a0 + (baseSpread * 2.15) / kSpecN;
			const auto y0 = cy - size * 0.14 + u * size * 0.28;
			const auto reach = rect.width() * 0.85;
			QPainterPath ray;
			ray.moveTo(exitX, y0);
			ray.lineTo(exitX + std::cos(a0) * reach, y0 + std::sin(a0) * reach);
			ray.lineTo(exitX + std::cos(a1) * reach, y0 + std::sin(a1) * reach + style::ConvertFloatScale(8.0));
			ray.closeSubpath();
			const auto rc = specCols[i];
			auto c0 = rc; c0.setAlpha(128);
			auto cMid = rc; cMid.setAlpha(62);
			auto cEnd = rc; cEnd.setAlpha(0);
			QLinearGradient rg(exitX, y0, rect.right(), y0 + std::sin((a0 + a1) * 0.5) * reach * 0.7);
			rg.setColorAt(0.0, c0);
			rg.setColorAt(0.55, cMid);
			rg.setColorAt(1.0, cEnd);
			p.setBrush(rg);
			p.drawPath(ray);
		}

		// Rotating crystalline triangular glass prism
		p.save();
		p.translate(cx, cy);
		p.rotate(tilt);
		QPainterPath tri;
		tri.moveTo(0.0, -size);
		tri.lineTo(size * 0.90, size * 0.68);
		tri.lineTo(-size * 0.90, size * 0.68);
		tri.closeSubpath();
		QLinearGradient tg(-size * 0.8, -size, size * 0.8, size * 0.7);
		tg.setColorAt(0.0, QColor(224, 242, 254, 115));
		tg.setColorAt(0.5, QColor(139, 92, 246, 46));
		tg.setColorAt(1.0, QColor(244, 114, 182, 95));
		p.setPen(Qt::NoPen);
		p.setBrush(tg);
		p.drawPath(tri);
		p.setBrush(Qt::NoBrush);
		p.setPen(QPen(QColor(255, 255, 255, 120), style::ConvertFloatScale(1.2)));
		p.drawLine(QPointF(0.0, -size), QPointF(size * 0.14, size * 0.68));
		p.setPen(QPen(QColor(125, 211, 252, 48), style::ConvertFloatScale(4.5)));
		p.drawPath(tri);
		p.setPen(QPen(QColor(240, 249, 255, 230), style::ConvertFloatScale(1.8)));
		p.drawPath(tri);
		p.restore();

		// Tiny prism diamonds catching spectral light
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 12; ++i) {
			const auto dx = rect.left() + rect.width() * (0.46 + ((i * 53 + 7) % 50) / 100.0);
			const auto dy = rect.top() + rect.height() * (0.14 + ((i * 37 + 13) % 54) / 100.0);
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.5));
			const auto r = style::ConvertFloatScale((i % 3 == 0) ? 4.2 : 2.6);
			auto sc = specCols[i % kSpecN];
			sc.setAlpha(int(210 * tw));
			p.setBrush(sc);
			QPainterPath dm;
			dm.moveTo(dx, dy - r);
			dm.lineTo(dx + r * 0.65, dy);
			dm.lineTo(dx, dy + r);
			dm.lineTo(dx - r * 0.65, dy);
			dm.closeSubpath();
			p.drawPath(dm);
		}
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_matrix"_q) {
		// ★ Dev: Neon Pulse (upgraded) — double-glow concentric radar, outward sparks & horizon bloom (seamless 9s)
		const auto uLoop = SeamlessUnit(9000);
		const auto ph = uLoop * kPiConst * 2.0;
		QLinearGradient bg(rect.topLeft(), rect.bottomLeft());
		bg.setColorAt(0.0, QColor(0x0A, 0x03, 0x0F));
		bg.setColorAt(0.44, QColor(0x2B, 0x08, 0x24));
		bg.setColorAt(1.0, QColor(0x0D, 0x05, 0x19));
		p.fillRect(rect, bg);

		const auto cx = rect.left() + rect.width() * 0.5;
		const auto cy = rect.top() + rect.height() * 0.36;
		const auto maxR = std::max(rect.width(), rect.height()) * 0.76;
		const auto coreR = std::max(1.0, maxR * (0.30 + 0.07 * std::sin(ph * 2.0)));
		QRadialGradient core(cx, cy, coreR);
		core.setColorAt(0.0, QColor(244, 63, 126, 185));
		core.setColorAt(0.45, QColor(245, 158, 11, 95));
		core.setColorAt(0.78, QColor(168, 85, 247, 40));
		core.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, core);

		p.setBrush(Qt::NoBrush);
		for (int i = 0; i < 4; ++i) {
			const auto prog = std::fmod(uLoop * 2.0 + i * 0.25, 1.0);
			const auto r = maxR * (0.08 + prog * 0.88);
			const auto a = int(std::sin(prog * kPiConst) * 205);
			const auto baseC = (i % 2 == 0) ? QColor(255, 88, 148) : QColor(251, 191, 36);
			auto glowC = baseC; glowC.setAlpha(a / 4);
			p.setPen(QPen(glowC, std::max(3.0, style::ConvertFloatScale(7.0 - prog * 3.5))));
			p.drawEllipse(QPointF(cx, cy), r, r);
			auto coreC = baseC; coreC.setAlpha(a);
			p.setPen(QPen(coreC, std::max(1.4, style::ConvertFloatScale(2.4 - prog * 1.2))));
			p.drawEllipse(QPointF(cx, cy), r, r);
		}
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 14; ++i) {
			const auto ang = (i * 2.0 * kPiConst / 14.0) + ph * 0.5;
			const auto sp = std::fmod(uLoop * (1 + (i % 2)) + i * 0.17, 1.0);
			const auto sr = maxR * (0.08 + sp * 0.65);
			const auto sx = cx + std::cos(ang) * sr;
			const auto sy = cy + std::sin(ang) * sr * 0.56;
			const auto sa = int(std::sin(sp * kPiConst) * 210);
			p.setBrush((i % 2 == 0) ? QColor(255, 224, 150, sa) : QColor(255, 118, 168, sa));
			const auto pr = style::ConvertFloatScale(1.4 + (1.0 - sp) * 1.2);
			p.drawEllipse(QPointF(sx, sy), pr, pr);
		}
		const auto by = rect.top() + rect.height() * (0.35 + 0.03 * std::sin(ph));
		const auto bloomH = style::ConvertFloatScale(12.0);
		QLinearGradient bloom(rect.left(), by - bloomH, rect.right(), by + bloomH);
		bloom.setColorAt(0.0, QColor(0, 0, 0, 0));
		bloom.setColorAt(0.30, QColor(244, 63, 126, 55));
		bloom.setColorAt(0.50, QColor(255, 224, 150, 90));
		bloom.setColorAt(0.70, QColor(168, 85, 247, 55));
		bloom.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(QRectF(rect.left(), by - bloomH, rect.width(), bloomH * 2.0), bloom);

		const auto beamH = style::ConvertFloatScale(1.6);
		QLinearGradient beam(rect.left(), by - beamH, rect.right(), by + beamH);
		beam.setColorAt(0.0, QColor(0, 0, 0, 0));
		beam.setColorAt(0.30, QColor(255, 130, 178, 215));
		beam.setColorAt(0.50, QColor(255, 244, 210, 250));
		beam.setColorAt(0.70, QColor(168, 85, 247, 215));
		beam.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(QRectF(rect.left(), by - beamH, rect.width(), beamH * 2.0), beam);
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_blackhole"_q) {
		// ★ Dev: Black Hole (Interstellar Gargantua style) — lensing arches, photon ring & rotating plasma disk (seamless 16s)
		const auto uLoop = SeamlessUnit(16000);
		const auto ph = uLoop * kPiConst * 2.0;
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x02, 0x01, 0x05));
		bg.setColorAt(0.55, QColor(0x0B, 0x05, 0x0F));
		bg.setColorAt(1.0, QColor(0x03, 0x03, 0x08));
		p.fillRect(rect, bg);

		p.setPen(Qt::NoPen);
		for (int i = 0; i < 34; ++i) {
			const auto sx = rect.left() + ((i * 83 + 17) % 97) / 97.0 * rect.width();
			const auto sy = rect.top() + ((i * 53 + 11) % 78) / 100.0 * rect.height();
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.37));
			p.setBrush((i % 5 == 0) ? QColor(255, 228, 180, int(215 * tw)) : QColor(210, 228, 255, int(185 * tw)));
			const auto r = style::ConvertFloatScale((i % 6 == 0) ? 1.8 : 1.0);
			p.drawEllipse(QPointF(sx, sy), r, r);
		}

		const auto cx = rect.left() + rect.width() * 0.5;
		const auto cy = rect.top() + rect.height() * 0.40;
		const auto bhR = std::max(8.0, std::min(rect.width(), rect.height()) * 0.19);
		const auto diskW = bhR * 3.8;
		const auto diskH = bhR * 0.46;

		QRadialGradient halo(cx, cy, std::max(1.0, bhR * 4.2));
		halo.setColorAt(0.14, QColor(255, 168, 68, 145));
		halo.setColorAt(0.36, QColor(234, 88, 12, 72));
		halo.setColorAt(0.65, QColor(126, 34, 206, 32));
		halo.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, halo);

		p.save();
		p.translate(cx, cy);
		p.rotate(-10.0);

		// 1. Gravitational lensing bent top & bottom arches (Qt angles are CCW, so negate Android CW angles!)
		const auto lensOuter = QRectF(-bhR * 1.34, -bhR * 1.32, bhR * 2.68, bhR * 2.64);
		p.setBrush(Qt::NoBrush);
		p.setPen(QPen(QColor(249, 115, 22, 105), bhR * 0.42, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(lensOuter, -188 * 16, -164 * 16);
		p.setPen(QPen(QColor(255, 234, 178, 235), bhR * 0.14, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(lensOuter, -192 * 16, -156 * 16);

		const auto lensBot = QRectF(-bhR * 1.24, -bhR * 1.22, bhR * 2.48, bhR * 2.44);
		p.setPen(QPen(QColor(234, 88, 12, 85), bhR * 0.24, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(lensBot, -12 * 16, -156 * 16);
		p.setPen(QPen(QColor(255, 210, 120, 190), bhR * 0.08, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(lensBot, -18 * 16, -144 * 16);

		// 2. Event horizon pure black shadow
		p.setPen(Qt::NoPen);
		p.setBrush(QColor(0x01, 0x01, 0x03));
		p.drawEllipse(QPointF(0, 0), bhR * 1.03, bhR * 1.03);

		// 3. Razor-thin photon ring framing the shadow
		p.setBrush(Qt::NoBrush);
		p.setPen(QPen(QColor(255, 242, 200, 230), std::max(1.8, style::ConvertFloatScale(2.2))));
		p.drawEllipse(QPointF(0, 0), bhR * 1.04, bhR * 1.04);
		p.setPen(QPen(QColor(251, 146, 60, 82), std::max(3.0, style::ConvertFloatScale(5.5))));
		p.drawEllipse(QPointF(0, 0), bhR * 1.08, bhR * 1.08);

		// 4. Front accretion disk bands crossing in front of the shadow
		const auto diskRect = QRectF(-diskW, -diskH, diskW * 2.0, diskH * 2.0);
		QLinearGradient diskGrad1(-diskW, 0, diskW, 0);
		diskGrad1.setColorAt(0.0, QColor(0, 0, 0, 0));
		diskGrad1.setColorAt(0.16, QColor(217, 70, 39, 150));
		diskGrad1.setColorAt(0.36, QColor(251, 191, 36, 230));
		diskGrad1.setColorAt(0.50, QColor(255, 247, 214, 245));
		diskGrad1.setColorAt(0.66, QColor(249, 115, 22, 225));
		diskGrad1.setColorAt(0.85, QColor(168, 85, 247, 120));
		diskGrad1.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.setPen(QPen(QBrush(diskGrad1), bhR * 0.44, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(diskRect, 0, -180 * 16);

		QLinearGradient diskGrad2(-diskW * 0.88, 0, diskW * 0.88, 0);
		diskGrad2.setColorAt(0.0, QColor(0, 0, 0, 0));
		diskGrad2.setColorAt(0.25, QColor(255, 205, 110, 210));
		diskGrad2.setColorAt(0.50, QColor(255, 252, 240, 255));
		diskGrad2.setColorAt(0.75, QColor(255, 180, 80, 200));
		diskGrad2.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.setPen(QPen(QBrush(diskGrad2), bhR * 0.13, Qt::SolidLine, Qt::RoundCap));
		p.drawArc(diskRect, 0, -180 * 16);

		// 5. Orbiting plasma streaks
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 16; ++i) {
			const auto ang = ph * (i % 2 == 0 ? 1.0 : 2.0) + i * (kPiConst * 2.0 / 16.0);
			const auto px = std::cos(ang) * diskW * (0.45 + (i % 4) * 0.12);
			const auto py = std::sin(ang) * diskH * (0.72 + (i % 3) * 0.16);
			if (std::sin(ang) > -0.15) {
				const auto a = int(130 + 115 * std::max(0.0, std::sin(ang)));
				p.setBrush(QColor(255, 236, 178, a));
				const auto r = style::ConvertFloatScale(1.5 + (i % 3) * 0.8);
				p.drawEllipse(QPointF(px, py), r, r);
			}
		}
		p.restore();
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_galaxy"_q) {
		// ★ Dev: Quasar (upgraded) — double-glow spiral accretion arms + star clusters + glowing core (seamless 16s)
		const auto ph = SeamlessPhase(16000);
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x04, 0x02, 0x0B));
		bg.setColorAt(0.5, QColor(0x17, 0x08, 0x33));
		bg.setColorAt(1.0, QColor(0x06, 0x11, 0x28));
		p.fillRect(rect, bg);

		const auto cx = rect.left() + rect.width() * 0.5;
		const auto cy = rect.top() + rect.height() * 0.38;
		const auto maxR = std::max(1.0, std::max(rect.width(), rect.height()) * 0.56);
		QRadialGradient halo(cx, cy, maxR);
		halo.setColorAt(0.0, QColor(251, 191, 36, 175));
		halo.setColorAt(0.28, QColor(168, 85, 247, 145));
		halo.setColorAt(0.62, QColor(56, 189, 248, 72));
		halo.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, halo);

		p.save();
		p.translate(cx, cy);
		p.rotate(-14.0);
		const QColor armBaseCols[] = {
			QColor(253, 224, 142),
			QColor(192, 132, 252),
			QColor(56, 189, 248),
		};
		for (int arm = 0; arm < 3; ++arm) {
			const auto baseA = ph + arm * (kPiConst * 2.0 / 3.0);
			QPainterPath sp;
			for (int s = 0; s <= 30; ++s) {
				const auto u = double(s) / 30.0;
				const auto ang = baseA + u * 2.95;
				const auto rx = maxR * (0.14 + u * 0.84);
				const auto ry = rx * 0.34;
				const auto x = std::cos(ang) * rx;
				const auto y = std::sin(ang) * ry;
				if (s == 0) sp.moveTo(x, y);
				else sp.lineTo(x, y);
			}
			p.setBrush(Qt::NoBrush);
			auto wideC = armBaseCols[arm]; wideC.setAlpha(46);
			p.setPen(QPen(wideC, style::ConvertFloatScale(7.5), Qt::SolidLine, Qt::RoundCap));
			p.drawPath(sp);
			auto crispC = armBaseCols[arm]; crispC.setAlpha(175);
			p.setPen(QPen(crispC, style::ConvertFloatScale(2.4), Qt::SolidLine, Qt::RoundCap));
			p.drawPath(sp);
			p.setPen(Qt::NoPen);
			p.setBrush(QColor(255, 250, 240, 215));
			for (int k = 1; k <= 4; ++k) {
				const auto ku = double(k) / 5.0;
				const auto ang = baseA + ku * 2.95;
				const auto kr = maxR * (0.14 + ku * 0.84);
				const auto kx = std::cos(ang) * kr;
				const auto ky = std::sin(ang) * kr * 0.34;
				const auto dotR = style::ConvertFloatScale(1.2 + (k % 2) * 0.7);
				p.drawEllipse(QPointF(kx, ky), dotR, dotR);
			}
		}
		const auto coreR = style::ConvertFloatScale(11.0 + 2.8 * std::sin(ph * 2.0));
		const auto coreOuter = std::max(1.0, coreR * 2.8);
		QRadialGradient core(0, 0, coreOuter);
		core.setColorAt(0.0, QColor(255, 252, 240, 255));
		core.setColorAt(0.35, QColor(244, 114, 182, 200));
		core.setColorAt(0.65, QColor(168, 85, 247, 75));
		core.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.setPen(Qt::NoPen);
		p.setBrush(core);
		p.drawEllipse(QPointF(0, 0), coreOuter, coreOuter);
		p.restore();

		p.setPen(Qt::NoPen);
		for (int i = 0; i < 34; ++i) {
			const auto sx = rect.left() + ((i * 79 + 13) % 97) / 97.0 * rect.width();
			const auto sy = rect.top() + ((i * 47 + 7) % 72) / 100.0 * rect.height();
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.3));
			p.setBrush((i % 4 == 0) ? QColor(255, 226, 160, int(220 * tw)) : QColor(224, 242, 254, int(210 * tw)));
			const auto r = style::ConvertFloatScale((i % 5 == 0) ? 2.0 : 1.1);
			p.drawEllipse(QPointF(sx, sy), r, r);
		}
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDevExclusive && info.bannerPattern == u"dev_ember"_q) {
		// ★ Dev: Plasma Arc — dual-pole high-voltage magnetic plasma arcs with vertical corona plumes (seamless 10s)
		const auto uLoop = SeamlessUnit(10000);
		const auto ph = uLoop * kPiConst * 2.0;
		QLinearGradient bg(rect.topLeft(), rect.bottomLeft());
		bg.setColorAt(0.0, QColor(0x0A, 0x02, 0x08));
		bg.setColorAt(0.55, QColor(0x23, 0x06, 0x0F));
		bg.setColorAt(1.0, QColor(0x0F, 0x04, 0x0C));
		p.fillRect(rect, bg);

		const auto lx = rect.left() + rect.width() * 0.14;
		const auto rx = rect.left() + rect.width() * 0.86;
		const auto py = rect.top() + rect.height() * 0.36;

		for (int pole = 0; pole < 2; ++pole) {
			const auto px = (pole == 0) ? lx : rx;
			const auto pulse = 0.85 + 0.15 * std::sin(ph * 2.0 + pole * kPiConst);
			QRadialGradient corona(px, py, std::max(1.0, rect.height() * 0.62 * pulse));
			corona.setColorAt(0.0, QColor(255, 224, 150, 185));
			corona.setColorAt(0.25, QColor(249, 115, 22, 120));
			corona.setColorAt(0.58, QColor(225, 29, 72, 46));
			corona.setColorAt(1.0, QColor(0, 0, 0, 0));
			p.fillRect(rect, corona);

			const auto colHalf = style::ConvertFloatScale(28.0);
			QLinearGradient pillar(px - colHalf, 0, px + colHalf, 0);
			pillar.setColorAt(0.0, QColor(0, 0, 0, 0));
			pillar.setColorAt(0.5, QColor(251, 146, 60, 45));
			pillar.setColorAt(1.0, QColor(0, 0, 0, 0));
			p.fillRect(QRectF(px - colHalf, rect.top(), colHalf * 2.0, rect.height()), pillar);
		}

		// 4 high-voltage multi-harmonic plasma discharge arcs spanning between the poles
		const QColor arcCols[] = {
			QColor(249, 115, 22),
			QColor(244, 63, 94),
			QColor(192, 38, 211),
			QColor(253, 224, 142),
		};
		p.setBrush(Qt::NoBrush);
		constexpr int segs = 28;
		for (int k = 0; k < 4; ++k) {
			QPainterPath arc;
			const auto dir = (k % 2 == 0) ? 1.0 : -1.0;
			const auto archSign = (k < 2) ? -1.0 : 1.0;
			const auto archH = rect.height() * (0.14 + (k % 2) * 0.12);
			for (int i = 0; i <= segs; ++i) {
				const auto u = double(i) / segs;
				const auto env = std::sin(u * kPiConst);
				const auto x = lx + (rx - lx) * u;
				const auto jitter = (
					std::sin(u * kPiConst * 5.0 + ph * 3.0 * dir + k * 1.4) * 10.0
					+ std::sin(u * kPiConst * 11.0 - ph * 5.0 + k * 2.1) * 4.5
				) * style::ConvertFloatScale(1.0) * env;
				const auto y = py + archSign * archH * env * (0.72 + 0.28 * std::sin(ph * 2.0 + k)) + jitter;
				if (i == 0) arc.moveTo(x, y);
				else arc.lineTo(x, y);
			}
			auto glowC = arcCols[k]; glowC.setAlpha(56);
			auto midC = arcCols[k]; midC.setAlpha(185);
			p.setPen(QPen(glowC, style::ConvertFloatScale(7.5), Qt::SolidLine, Qt::RoundCap));
			p.drawPath(arc);
			p.setPen(QPen(midC, style::ConvertFloatScale(2.6), Qt::SolidLine, Qt::RoundCap));
			p.drawPath(arc);
			p.setPen(QPen(QColor(255, 250, 235, 235), style::ConvertFloatScale(1.1), Qt::SolidLine, Qt::RoundCap));
			p.drawPath(arc);
		}

		// Pole rings + white-hot nuclei
		for (int pole = 0; pole < 2; ++pole) {
			const auto px = (pole == 0) ? lx : rx;
			const auto rCore = style::ConvertFloatScale(7.5 + 1.8 * std::sin(ph * 3.0 + pole * 1.5));
			p.setPen(Qt::NoPen);
			p.setBrush(QColor(255, 250, 232, 255));
			p.drawEllipse(QPointF(px, py), rCore, rCore);
			p.setBrush(Qt::NoBrush);
			p.setPen(QPen(QColor(253, 186, 116, 165), style::ConvertFloatScale(1.3)));
			p.drawEllipse(QPointF(px, py), rCore * 2.1, rCore * 2.1);
		}

		// Ionized sparks orbiting poles
		p.setPen(Qt::NoPen);
		p.setBrush(QColor(255, 232, 175, 210));
		for (int i = 0; i < 16; ++i) {
			const auto pole = i % 2;
			const auto cxp = (pole == 0) ? lx : rx;
			const auto ang = ph * (pole == 0 ? 2.0 : -2.0) + i * (kPiConst * 2.0 / 8.0);
			const auto rxO = style::ConvertFloatScale(22.0 + (i % 4) * 14.0);
			const auto ryO = style::ConvertFloatScale(14.0 + (i % 3) * 12.0);
			const auto sx = cxp + std::cos(ang) * rxO;
			const auto sy = py + std::sin(ang) * ryO;
			const auto sr = style::ConvertFloatScale(1.2 + (i % 2) * 0.7);
			p.drawEllipse(QPointF(sx, sy), sr, sr);
		}
		PaintBannerWatermarkPill(p, rect, u"DEV"_q, QColor(255, 223, 133, 125));
	} else if (info.bannerType == u"pattern"_q && allowDonorExclusive && info.bannerPattern == u"donor_gold"_q) {
		// ✦ Supporter: Liquid Gold — sculpted 24K molten gold organic contour pools & kintsugi veins (seamless 14s)
		const auto ph = SeamlessPhase(14000);
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x10, 0x0B, 0x06));
		bg.setColorAt(0.5, QColor(0x24, 0x17, 0x0B));
		bg.setColorAt(1.0, QColor(0x0B, 0x08, 0x05));
		p.fillRect(rect, bg);

		const auto sx = rect.left() + rect.width() * (0.5 + 0.36 * std::sin(ph));
		QRadialGradient wash(sx, rect.top() + rect.height() * 0.28, std::max(1.0, rect.width() * 0.7));
		wash.setColorAt(0.0, QColor(245, 185, 72, 95));
		wash.setColorAt(0.5, QColor(180, 118, 30, 35));
		wash.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, wash);

		constexpr double bcx[] = { 0.22, 0.78, 0.52 };
		constexpr double bcy[] = { 0.30, 0.28, 0.56 };
		constexpr double brBase[] = { 0.34, 0.30, 0.26 };
		for (int m = 0; m < 3; ++m) {
			const auto cxm = rect.left() + rect.width() * (bcx[m] + 0.04 * std::sin(ph + m * 2.0));
			const auto cym = rect.top() + rect.height() * (bcy[m] + 0.04 * std::cos(ph + m * 1.6));
			const auto maxR = std::min(rect.width(), rect.height()) * brBase[m] * 1.45;
			for (int ring = 3; ring >= 0; --ring) {
				const auto rr = maxR * (0.42 + ring * 0.22);
				QPainterPath blob;
				constexpr int steps = 36;
				for (int i = 0; i <= steps; ++i) {
					const auto theta = (kPiConst * 2.0 * i) / steps;
					const auto wobble = 1.0
						+ 0.16 * std::cos(3.0 * theta + ph * (m % 2 == 0 ? 1.0 : -1.0) + m + ring * 0.25)
						+ 0.09 * std::sin(2.0 * theta - ph + ring * 0.4);
					const auto x = cxm + std::cos(theta) * rr * wobble * 1.32;
					const auto y = cym + std::sin(theta) * rr * wobble * 0.88;
					if (i == 0) blob.moveTo(x, y);
					else blob.lineTo(x, y);
				}
				blob.closeSubpath();
				if (ring == 3) {
					QRadialGradient bgBlob(cxm - rr * 0.25, cym - rr * 0.25, std::max(1.0, rr * 1.6));
					bgBlob.setColorAt(0.0, QColor(198, 134, 42, 120));
					bgBlob.setColorAt(0.65, QColor(88, 52, 14, 60));
					bgBlob.setColorAt(1.0, QColor(0, 0, 0, 0));
					p.setPen(Qt::NoPen);
					p.setBrush(bgBlob);
					p.drawPath(blob);
				}
				const auto alpha = 215 - ring * 44;
				const auto col = (ring % 2 == 0) ? QColor(255, 228, 148, alpha) : QColor(217, 155, 52, alpha);
				p.setBrush(Qt::NoBrush);
				p.setPen(QPen(col, style::ConvertFloatScale(ring == 0 ? 2.1 : 1.25)));
				p.drawPath(blob);
			}
		}
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 16; ++i) {
			const auto gx = rect.left() + ((i * 71 + 19) % 97) / 97.0 * rect.width();
			const auto gy = rect.top() + ((i * 41 + 7) % 68) / 100.0 * rect.height();
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.7));
			p.setBrush(QColor(255, 232, 160, int(220 * tw)));
			p.drawRect(QRectF(gx - style::ConvertFloatScale(1.5), gy - style::ConvertFloatScale(0.8), style::ConvertFloatScale(3.0), style::ConvertFloatScale(1.6)));
		}
		PaintBannerWatermarkPill(p, rect, u"SUPPORTER"_q, QColor(45, 212, 191, 155));
	} else if (info.bannerType == u"pattern"_q && allowDonorExclusive && info.bannerPattern == u"donor_velvet"_q) {
		// ✦ Supporter: Royal Velvet (upgraded) — volumetric spotlight shafts + haloed champagne bokeh (seamless 14s)
		const auto uLoop = SeamlessUnit(14000);
		const auto ph = uLoop * kPiConst * 2.0;
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x28, 0x05, 0x18));
		bg.setColorAt(0.45, QColor(0x5D, 0x0E, 0x2E));
		bg.setColorAt(1.0, QColor(0x1A, 0x03, 0x0E));
		p.fillRect(rect, bg);

		const auto lx = rect.left() + rect.width() * (0.5 + 0.24 * std::sin(ph));
		const auto ly = rect.top() + rect.height() * 0.22;
		QRadialGradient spot(lx, ly, std::max(rect.width() * 0.78, 1.0));
		spot.setColorAt(0.0, QColor(255, 196, 118, 155));
		spot.setColorAt(0.48, QColor(217, 75, 119, 82));
		spot.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, spot);

		p.setPen(Qt::NoPen);
		for (int bIdx = -1; bIdx <= 1; ++bIdx) {
			const auto ox = lx + bIdx * rect.width() * 0.08;
			const auto bx = rect.left() + rect.width() * 0.5 + bIdx * rect.width() * 0.34 + std::sin(ph + bIdx) * rect.width() * 0.08;
			QPainterPath beam;
			beam.moveTo(ox - style::ConvertFloatScale(10.), rect.top());
			beam.lineTo(ox + style::ConvertFloatScale(10.), rect.top());
			beam.lineTo(bx + style::ConvertFloatScale(42.), rect.bottom());
			beam.lineTo(bx - style::ConvertFloatScale(42.), rect.bottom());
			beam.closeSubpath();
			QLinearGradient bgBeam(0, rect.top(), 0, rect.bottom());
			bgBeam.setColorAt(0.0, QColor(255, 224, 160, 38));
			bgBeam.setColorAt(0.9, QColor(0, 0, 0, 0));
			p.setBrush(bgBeam);
			p.drawPath(beam);
		}
		for (int i = 0; i < 20; ++i) {
			const auto mult = 1 + (i % 2);
			const auto u = std::fmod(uLoop * mult + i * 0.173, 1.0);
			const auto bx = rect.left() + ((i * 53 + 17) % 97) / 97.0 * rect.width() + std::sin(ph + i) * style::ConvertFloatScale(14.);
			const auto by = rect.top() + rect.height() * (0.85 - u * 0.90);
			const auto br = style::ConvertFloatScale(2.8 + (i % 4) * 2.4);
			const auto alpha = int(std::sin(u * kPiConst) * 155);
			if (i % 3 == 0) {
				p.setPen(Qt::NoPen);
				p.setBrush(QColor(255, 218, 130, alpha / 3));
				p.drawEllipse(QPointF(bx, by), br * 1.8, br * 1.8);
				p.setBrush(QColor(255, 232, 168, alpha));
				p.drawEllipse(QPointF(bx, by), br, br);
			} else {
				p.setBrush(Qt::NoBrush);
				p.setPen(QPen(QColor(255, 224, 158, alpha), std::max(1.0, style::ConvertFloatScale(1.4))));
				p.drawEllipse(QPointF(bx, by), br * 1.25, br * 1.25);
			}
		}
		PaintBannerWatermarkPill(p, rect, u"SUPPORTER"_q, QColor(45, 212, 191, 155));
	} else if (info.bannerType == u"pattern"_q && allowDonorExclusive && info.bannerPattern == u"donor_emerald"_q) {
		// ✦ Supporter: Emerald Crystal — faceted cut emerald gemstone planes & shimmering light sweeps (seamless 14s)
		const auto ph = SeamlessPhase(14000);
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x01, 0x13, 0x0F));
		bg.setColorAt(0.48, QColor(0x05, 0x30, 0x26));
		bg.setColorAt(1.0, QColor(0x02, 0x16, 0x14));
		p.fillRect(rect, bg);

		const auto lx = rect.left() + rect.width() * (0.5 + 0.42 * std::sin(ph));
		QRadialGradient topGlint(lx, rect.top() + rect.height() * 0.22, std::max(1.0, rect.width() * 0.72));
		topGlint.setColorAt(0.0, QColor(110, 231, 183, 115));
		topGlint.setColorAt(0.52, QColor(16, 185, 129, 46));
		topGlint.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, topGlint);

		constexpr double fxCenters[] = { 0.14, 0.38, 0.64, 0.86, 0.27, 0.52, 0.76 };
		constexpr double fyCenters[] = { 0.26, 0.34, 0.28, 0.38, 0.56, 0.52, 0.58 };
		constexpr double fRadii[] = { 0.20, 0.26, 0.24, 0.21, 0.22, 0.27, 0.20 };
		for (int c = 0; c < 7; ++c) {
			const auto cx = rect.left() + rect.width() * fxCenters[c];
			const auto cy = rect.top() + rect.height() * fyCenters[c];
			const auto rr = std::min(rect.width(), rect.height()) * fRadii[c];
			const auto rot = ph * (c % 2 == 0 ? 0.5 : -0.5) + c * 0.9;
			for (int s = 0; s < 6; ++s) {
				const auto a0 = rot + s * (kPiConst * 2.0 / 6.0);
				const auto a1 = rot + (s + 1) * (kPiConst * 2.0 / 6.0);
				QPainterPath facet;
				facet.moveTo(cx, cy);
				facet.lineTo(cx + std::cos(a0) * rr * 1.18, cy + std::sin(a0) * rr * 0.92);
				facet.lineTo(cx + std::cos(a1) * rr * 1.18, cy + std::sin(a1) * rr * 0.92);
				facet.closeSubpath();
				const auto spec = 0.5 + 0.5 * std::cos(a0 - ph * 2.0 + c * 0.8);
				const auto fillA = int(18 + spec * 78);
				p.setPen(QPen(QColor(167, 243, 208, int(35 + spec * 110)), std::max(1.0, style::ConvertFloatScale(1.0))));
				p.setBrush((s % 2 == 0) ? QColor(16, 185, 129, fillA) : QColor(45, 212, 191, fillA));
				p.drawPath(facet);
			}
		}
		const auto swX = rect.left() + rect.width() * (0.5 + 0.58 * std::sin(ph - 0.5));
		const auto swHalf = style::ConvertFloatScale(55.0);
		QLinearGradient sweep(swX - swHalf, rect.top(), swX + swHalf, rect.bottom());
		sweep.setColorAt(0.0, QColor(209, 250, 229, 0));
		sweep.setColorAt(0.5, QColor(209, 250, 229, 46));
		sweep.setColorAt(1.0, QColor(209, 250, 229, 0));
		p.fillRect(rect, sweep);
		PaintBannerWatermarkPill(p, rect, u"SUPPORTER"_q, QColor(45, 212, 191, 155));
	} else if (info.bannerType == u"pattern"_q && allowDonorExclusive && info.bannerPattern == u"donor_pearl"_q) {
		// ✦ Supporter: Rose Pearl (upgraded) — mother-of-pearl orbs, satin sweep & diamond cross sparkles (seamless 14s)
		const auto ph = SeamlessPhase(14000);
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, QColor(0x28, 0x16, 0x2D));
		bg.setColorAt(0.5, QColor(0x47, 0x23, 0x42));
		bg.setColorAt(1.0, QColor(0x23, 0x19, 0x38));
		p.fillRect(rect, bg);

		constexpr double px[] = { 0.22, 0.78, 0.50, 0.36, 0.66 };
		constexpr double py[] = { 0.24, 0.28, 0.44, 0.58, 0.54 };
		const QColor cols[] = {
			QColor(251, 207, 232, 165),
			QColor(221, 214, 254, 158),
			QColor(253, 230, 138, 148),
			QColor(186, 230, 253, 138),
			QColor(249, 168, 212, 144),
		};
		constexpr double fx[] = { 1.0, -1.0, 2.0, -1.0, 1.0 };
		constexpr double fy[] = { 1.0, 2.0, -1.0, 2.0, -2.0 };
		const auto radBase = std::max(rect.width(), rect.height()) * 0.42;
		for (int i = 0; i < 5; ++i) {
			const auto ox = rect.left() + rect.width() * (px[i] + 0.14 * std::sin(ph * fx[i] + i * 1.25));
			const auto oy = rect.top() + rect.height() * (py[i] + 0.11 * std::cos(ph * fy[i] + i * 1.6));
			const auto rr = std::max(1.0, radBase * (0.85 + 0.15 * std::sin(ph * 2.0 + i)));
			auto soft = cols[i]; soft.setAlpha(0);
			QRadialGradient rg(ox, oy, rr);
			rg.setColorAt(0.0, cols[i]);
			rg.setColorAt(1.0, soft);
			p.fillRect(rect, rg);
		}
		const auto sx = rect.left() + rect.width() * (0.5 + 0.46 * std::sin(ph));
		const auto sw = std::max(style::ConvertFloatScale(64.), rect.width() * 0.28);
		QLinearGradient satin(sx - sw, rect.top(), sx + sw, rect.bottom());
		satin.setColorAt(0.0, QColor(255, 245, 252, 0));
		satin.setColorAt(0.5, QColor(255, 245, 252, 46));
		satin.setColorAt(1.0, QColor(255, 245, 252, 0));
		p.fillRect(rect, satin);

		for (int i = 0; i < 16; ++i) {
			const auto spx = rect.left() + ((i * 57 + 29) % 97) / 97.0 * rect.width();
			const auto spy = rect.top() + ((i * 39 + 11) % 64) / 100.0 * rect.height();
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.9));
			const auto r = style::ConvertFloatScale((i % 4 == 0) ? 4.2 : 2.2);
			const auto sc = QColor(255, 248, 252, int(220 * tw));
			p.setPen(QPen(sc, std::max(1.0, style::ConvertFloatScale(1.0))));
			p.drawLine(QPointF(spx - r, spy), QPointF(spx + r, spy));
			p.drawLine(QPointF(spx, spy - r), QPointF(spx, spy + r));
			p.setPen(Qt::NoPen);
			p.setBrush(sc);
			const auto dotR = style::ConvertFloatScale(1.1);
			p.drawEllipse(QPointF(spx, spy), dotR, dotR);
		}
		PaintBannerWatermarkPill(p, rect, u"SUPPORTER"_q, QColor(45, 212, 191, 155));
	} else if (info.bannerType == u"pattern"_q && info.bannerPattern == u"free_sunset"_q) {
		// Free animated banner #1: Sunset Drift — plum-terracotta-amber horizon, breathing sun & drifting cloud waves (seamless 14s)
		const auto ph = SeamlessPhase(14000);
		QLinearGradient bg(rect.topLeft(), rect.bottomLeft());
		bg.setColorAt(0.0, QColor(0x23, 0x11, 0x30));
		bg.setColorAt(0.36, QColor(0x6B, 0x24, 0x46));
		bg.setColorAt(0.68, QColor(0xBF, 0x5A, 0x48));
		bg.setColorAt(1.0, QColor(0xF2, 0xA6, 0x5A));
		p.fillRect(rect, bg);

		const auto sunX = rect.left() + rect.width() * (0.5 + 0.14 * std::sin(ph));
		const auto sunY = rect.top() + rect.height() * (0.46 + 0.03 * std::cos(ph));
		const auto sunR = std::max(1.0, std::min(rect.width(), rect.height()) * (0.42 + 0.04 * std::sin(ph * 2.0)));
		QRadialGradient sun(sunX, sunY, sunR);
		sun.setColorAt(0.0, QColor(255, 232, 168, 175));
		sun.setColorAt(0.52, QColor(249, 115, 92, 95));
		sun.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, sun);

		const QColor cols[] = {
			QColor(66, 20, 62, 92),
			QColor(36, 14, 46, 118),
		};
		p.setPen(Qt::NoPen);
		for (int rIdx = 0; rIdx < 2; ++rIdx) {
			const auto baseY = rect.top() + rect.height() * (0.52 + rIdx * 0.15);
			const auto amp = rect.height() * (0.06 + rIdx * 0.02);
			const auto wph = (rIdx == 0 ? ph : -ph) + rIdx * 2.0;
			QPainterPath cloud;
			cloud.moveTo(rect.left(), rect.bottom());
			for (int i = 0; i <= 20; ++i) {
				const auto u = double(i) / 20.0;
				cloud.lineTo(rect.left() + rect.width() * u, baseY + std::sin(u * kPiConst * 2.0 + wph) * amp);
			}
			cloud.lineTo(rect.right(), rect.bottom());
			cloud.closeSubpath();
			p.setBrush(cols[rIdx]);
			p.drawPath(cloud);
		}
		for (int i = 0; i < 14; ++i) {
			const auto sx = rect.left() + ((i * 73 + 11) % 97) / 97.0 * rect.width();
			const auto sy = rect.top() + ((i * 31 + 7) % 42) / 100.0 * rect.height();
			const auto tw = 0.25 + 0.75 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.4));
			p.setBrush(QColor(255, 244, 224, int(180 * tw)));
			const auto r = style::ConvertFloatScale((i % 4 == 0) ? 1.8 : 1.0);
			p.drawEllipse(QPointF(sx, sy), r, r);
		}
	} else if (info.bannerType == u"pattern"_q && info.bannerPattern == u"free_ocean"_q) {
		// Free animated banner #2: Moonlit Sea — twilight sky, glowing moon, coastal ridge & rippling moon-path (seamless 14s)
		const auto ph = SeamlessPhase(14000);
		const auto horizonY = rect.top() + rect.height() * 0.46;

		// 1. Night sky gradient
		QLinearGradient sky(rect.left(), rect.top(), rect.left(), std::max(horizonY, double(rect.top() + 1)));
		sky.setColorAt(0.0, QColor(0x03, 0x08, 0x16));
		sky.setColorAt(0.58, QColor(0x07, 0x1B, 0x36));
		sky.setColorAt(1.0, QColor(0x10, 0x35, 0x56));
		p.fillRect(QRectF(rect.left(), rect.top(), rect.width(), horizonY - rect.top()), sky);

		// 2. Twinkling stars strictly in upper sky
		p.setPen(Qt::NoPen);
		for (int i = 0; i < 20; ++i) {
			const auto sx = rect.left() + ((i * 73 + 11) % 97) / 97.0 * rect.width();
			const auto sy = rect.top() + ((i * 29 + 5) % 40) / 100.0 * rect.height();
			const auto tw = 0.2 + 0.8 * (0.5 + 0.5 * std::sin(ph * 2.0 + i * 1.9));
			p.setBrush(QColor(224, 242, 254, int(200 * tw)));
			const auto r = style::ConvertFloatScale((i % 5 == 0) ? 1.7 : 0.95);
			p.drawEllipse(QPointF(sx, sy), r, r);
		}

		// 3. Glowing moon & atmospheric halo
		const auto moonX = rect.left() + rect.width() * 0.72;
		const auto moonY = rect.top() + rect.height() * 0.21;
		const auto moonR = std::max(style::ConvertFloatScale(8.0), std::min(rect.width(), rect.height()) * 0.095);
		const auto haloR = std::max(1.0, moonR * 4.4);
		QRadialGradient moonHalo(moonX, moonY, haloR);
		moonHalo.setColorAt(0.0, QColor(186, 230, 253, 120));
		moonHalo.setColorAt(0.46, QColor(56, 189, 248, 42));
		moonHalo.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.setBrush(moonHalo);
		p.drawEllipse(QPointF(moonX, moonY), haloR, haloR);
		p.setBrush(QColor(0xF0, 0xF9, 0xFF));
		p.drawEllipse(QPointF(moonX, moonY), moonR, moonR);

		// 4. Deep moonlit water surface below horizon
		QLinearGradient water(rect.left(), horizonY, rect.left(), rect.bottom());
		water.setColorAt(0.0, QColor(0x0A, 0x2C, 0x4A));
		water.setColorAt(0.48, QColor(0x04, 0x17, 0x29));
		water.setColorAt(1.0, QColor(0x02, 0x0B, 0x16));
		p.fillRect(QRectF(rect.left(), horizonY, rect.width(), rect.bottom() - horizonY + 1), water);

		// 5. Distant dark coastal island silhouette
		QPainterPath ridge;
		ridge.moveTo(rect.left(), horizonY);
		ridge.lineTo(rect.left(), horizonY - rect.height() * 0.08);
		ridge.quadTo(rect.left() + rect.width() * 0.14, horizonY - rect.height() * 0.13, rect.left() + rect.width() * 0.30, horizonY - rect.height() * 0.02);
		ridge.quadTo(rect.left() + rect.width() * 0.42, horizonY - rect.height() * 0.04, rect.left() + rect.width() * 0.50, horizonY);
		ridge.closeSubpath();
		p.setBrush(QColor(0x04, 0x0E, 0x1C));
		p.drawPath(ridge);

		// 6. Calm luminous horizon line
		QLinearGradient hLine(moonX - rect.width() * 0.35, horizonY, moonX + rect.width() * 0.35, horizonY);
		hLine.setColorAt(0.0, QColor(0, 0, 0, 0));
		hLine.setColorAt(0.5, QColor(186, 230, 253, 115));
		hLine.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(QRectF(rect.left(), horizonY - style::ConvertFloatScale(1.0), rect.width(), style::ConvertFloatScale(2.5)), hLine);

		// 7. Vertical shimmering moon-path reflection bars on the water
		p.setBrush(Qt::NoBrush);
		constexpr int rows = 14;
		for (int rIdx = 0; rIdx < rows; ++rIdx) {
			const auto u = double(rIdx) / (rows - 1);
			const auto ry = horizonY + style::ConvertFloatScale(4.0) + u * (rect.height() * 0.42);
			const auto sway = std::sin(ph * (rIdx % 2 == 0 ? 2.0 : -2.0) + rIdx * 0.85) * style::ConvertFloatScale(5.0 + u * 16.0);
			const auto halfW = style::ConvertFloatScale(10.0 + u * 48.0) * (0.76 + 0.24 * std::sin(ph * 3.0 + rIdx));
			const auto a = int((210.0 - u * 135.0) * (0.72 + 0.28 * std::cos(ph * 2.0 + rIdx * 1.1)));
			p.setPen(QPen(QColor(186, 230, 253, std::max(16, a)), style::ConvertFloatScale(1.5 + u * 2.1), Qt::SolidLine, Qt::RoundCap));
			p.drawLine(QPointF(moonX + sway - halfW, ry), QPointF(moonX + sway + halfW, ry));
		}
	} else if (info.bannerType == u"solid"_q) {
		p.fillRect(rect, c1);
		QRadialGradient sheen(rect.center().x(), rect.top(), rect.width() * 0.85);
		sheen.setColorAt(0.0, QColor(255, 255, 255, 36));
		sheen.setColorAt(1.0, QColor(0, 0, 0, 0));
		p.fillRect(rect, sheen);
	} else if (info.bannerType == u"pattern"_q) {
		QLinearGradient bg(rect.topLeft(), rect.bottomRight());
		bg.setColorAt(0.0, c1);
		bg.setColorAt(1.0, c2);
		p.fillRect(rect, bg);

		auto patCol = (c1.lightness() > 145) ? QColor(0, 0, 0, 38) : QColor(255, 255, 255, 38);
		if (info.bannerPattern == u"grid"_q) {
			p.setPen(QPen(patCol, 1.));
			const auto step = style::ConvertScale(22);
			for (int x = rect.left(); x <= rect.right(); x += step) {
				p.drawLine(x, rect.top(), x, rect.bottom());
			}
			for (int y = rect.top(); y <= rect.bottom(); y += step) {
				p.drawLine(rect.left(), y, rect.right(), y);
			}
		} else if (info.bannerPattern == u"dots"_q) {
			p.setPen(Qt::NoPen);
			p.setBrush(patCol);
			const auto step = style::ConvertScale(18);
			const auto r = style::ConvertScale(2);
			for (int y = rect.top() + step / 2; y <= rect.bottom(); y += step) {
				for (int x = rect.left() + step / 2; x <= rect.right(); x += step) {
					p.drawEllipse(QPoint(x, y), r, r);
				}
			}
		} else if (info.bannerPattern == u"diagonal"_q) {
			p.setPen(QPen(patCol, style::ConvertScale(2)));
			const auto step = style::ConvertScale(20);
			for (int d = -rect.height(); d < rect.width() + rect.height(); d += step) {
				p.drawLine(rect.left() + d, rect.top(), rect.left() + d - rect.height(), rect.bottom());
			}
		} else if (info.bannerPattern == u"waves"_q) {
			p.setPen(QPen(patCol, style::ConvertScale(2)));
			p.setBrush(Qt::NoBrush);
			const auto stepY = style::ConvertScale(24);
			for (int y = rect.top() + stepY / 2; y <= rect.bottom() + stepY; y += stepY) {
				QPainterPath wave;
				wave.moveTo(rect.left(), y);
				for (int x = rect.left(); x <= rect.right() + 24; x += 24) {
					const auto dy = std::sin(double(x) * 0.06) * style::ConvertScale(6);
					wave.lineTo(x, y + dy);
				}
				p.drawPath(wave);
			}
		} else if (info.bannerPattern == u"circles"_q) {
			p.setPen(QPen(patCol, style::ConvertScale(1.5)));
			p.setBrush(Qt::NoBrush);
			const auto cx = rect.center().x();
			const auto cy = rect.center().y();
			for (int r = style::ConvertScale(28); r < std::max(rect.width(), rect.height()); r += style::ConvertScale(26)) {
				p.drawEllipse(QPoint(cx, cy), r, r);
			}
		}
	} else if (info.bannerType == u"image"_q || info.bannerType == u"gif"_q || info.bannerType == u"mp4"_q) {
		QImage img = mediaFrame;
		if (img.isNull() && info.bannerType != u"mp4"_q && !info.bannerMediaPath.isEmpty()) {
			img.load(info.bannerMediaPath);
		}
		if (!img.isNull()) {
			const auto imgRatio = double(img.width()) / std::max(img.height(), 1);
			const auto boxRatio = double(rect.width()) / std::max(rect.height(), 1);
			QRectF src;
			if (imgRatio > boxRatio) {
				const auto srcW = img.height() * boxRatio;
				src = QRectF((img.width() - srcW) / 2., 0, srcW, img.height());
			} else {
				const auto srcH = img.width() / std::max(boxRatio, 0.01);
				src = QRectF(0, (img.height() - srcH) / 2., img.width(), srcH);
			}
			p.drawImage(QRectF(rect), img, src);
		} else {
			p.fillRect(rect, c1);
		}
	}

	// Progressive bottom blur over lower half of the banner (smooth frosted dissolve into profile)
	if (!LiteMode() && pxW >= 16 && pxH >= 24) {
		p.end();
		sBannerBuf.setDevicePixelRatio(1.0);
		const auto stripY = int(pxH * 0.42);
		const auto stripH = pxH - stripY;
		if (stripH >= 8) {
			auto strip = sBannerBuf.copy(0, stripY, pxW, stripH);
			const auto smallW = std::max(4, pxW / 12);
			const auto smallH = std::max(4, stripH / 12);
			auto blurred = strip.scaled(
				smallW,
				smallH,
				Qt::IgnoreAspectRatio,
				Qt::SmoothTransformation
			).scaled(
				pxW,
				stripH,
				Qt::IgnoreAspectRatio,
				Qt::SmoothTransformation);
			blurred.setDevicePixelRatio(1.0);
			{
				QPainter mp(&blurred);
				mp.setCompositionMode(QPainter::CompositionMode_DestinationIn);
				QLinearGradient maskGrad(0, 0, 0, stripH);
				maskGrad.setColorAt(0.00, QColor(0, 0, 0, 0));
				maskGrad.setColorAt(0.32, QColor(0, 0, 0, 145));
				maskGrad.setColorAt(0.68, QColor(0, 0, 0, 245));
				maskGrad.setColorAt(1.00, QColor(0, 0, 0, 255));
				mp.fillRect(0, 0, pxW, stripH, maskGrad);
			}
			{
				QPainter bp(&sBannerBuf);
				bp.setCompositionMode(QPainter::CompositionMode_SourceOver);
				bp.drawImage(QPoint(0, stripY), blurred);
			}
		}
		sBannerBuf.setDevicePixelRatio(dpr);
		p.begin(&sBannerBuf);
		p.setRenderHint(QPainter::Antialiasing, true);
		p.setRenderHint(QPainter::SmoothPixmapTransform, true);
	}

	// Subtle top scrim for action icons + silky multi-stop bottom fade into exact UI background (zero hard edge)
	const auto bgFade = fadeBgColor.isValid() ? fadeBgColor : st::boxBg->c;
	auto fade0 = bgFade; fade0.setAlpha(0);
	auto fade1 = bgFade; fade1.setAlpha(44);
	auto fade2 = bgFade; fade2.setAlpha(132);
	auto fade3 = bgFade; fade3.setAlpha(216);
	auto fade4 = bgFade; fade4.setAlpha(252);
	auto fade5 = bgFade; fade5.setAlpha(255);

	QLinearGradient topScrim(0, rect.top(), 0, rect.top() + rect.height() * 0.32);
	topScrim.setColorAt(0.0, QColor(0, 0, 0, 74));
	topScrim.setColorAt(1.0, QColor(0, 0, 0, 0));
	p.fillRect(rect, topScrim);

	QLinearGradient bottomFade(0, rect.top(), 0, rect.bottom());
	bottomFade.setColorAt(0.00, fade0);
	bottomFade.setColorAt(0.40, fade0);
	bottomFade.setColorAt(0.56, fade1);
	bottomFade.setColorAt(0.72, fade2);
	bottomFade.setColorAt(0.85, fade3);
	bottomFade.setColorAt(0.95, fade4);
	bottomFade.setColorAt(1.00, fade5);
	p.fillRect(rect, bottomFade);
	p.end();

	targetPainter.save();
	targetPainter.setOpacity(std::clamp(opacity, 0.0, 1.0));
	targetPainter.setClipRect(targetRect, Qt::IntersectClip);
	targetPainter.drawImage(targetRect.topLeft(), sBannerBuf);
	targetPainter.restore();
}

void PaintFallbackProfileBackdrop(
		QPainter &p,
		QRect rect,
		float64 opacity,
		QColor fadeBgColor) {
	if (rect.isEmpty() || opacity <= 0.01) {
		return;
	}
	p.save();
	p.setOpacity(std::clamp(opacity, 0.0, 1.0));
	PainterHighQualityEnabler hq(p);

	const auto &roles = CurrentM3Roles();
	const auto bgFade = fadeBgColor.isValid() ? fadeBgColor : st::windowBg->c;
	const auto isDark = bgFade.lightness() < 128;

	const auto topSurf = roles.surfaceContainerHigh.isValid()
		? roles.surfaceContainerHigh
		: (isDark ? bgFade.lighter(135) : bgFade.darker(106));
	const auto midSurf = roles.surfaceContainer.isValid()
		? roles.surfaceContainer
		: (isDark ? bgFade.lighter(118) : bgFade.darker(103));

	QLinearGradient baseGrad(0, rect.top(), 0, rect.bottom());
	baseGrad.setColorAt(0.0, topSurf);
	baseGrad.setColorAt(0.58, midSurf);
	baseGrad.setColorAt(1.0, bgFade);
	p.fillRect(rect, baseGrad);

	auto aura1 = roles.primaryContainer.isValid() ? roles.primaryContainer : st::windowBgActive->c;
	aura1.setAlpha(isDark ? 82 : 58);
	auto aura2 = roles.secondaryContainer.isValid() ? roles.secondaryContainer : aura1;
	aura2.setAlpha(isDark ? 32 : 24);
	QRadialGradient aura(rect.center().x(), rect.top() + rect.height() * 0.14, std::max(rect.width() * 0.78, 1.));
	aura.setColorAt(0.0, aura1);
	aura.setColorAt(0.52, aura2);
	aura.setColorAt(1.0, QColor(0, 0, 0, 0));
	p.fillRect(rect, aura);

	auto dotCol = roles.onSurface.isValid() ? roles.onSurface : st::windowFg->c;
	dotCol.setAlpha(isDark ? 14 : 11);
	p.setPen(Qt::NoPen);
	p.setBrush(dotCol);
	const auto step = style::ConvertScale(20);
	const auto dotR = std::max(1.0, style::ConvertScale(1.2));
	const auto maxY = rect.top() + int(rect.height() * 0.78);
	for (int y = rect.top() + step / 2; y <= maxY; y += step) {
		for (int x = rect.left() + step / 2; x <= rect.right(); x += step) {
			p.drawEllipse(QPointF(x, y), dotR, dotR);
		}
	}

	auto f0 = bgFade; f0.setAlpha(0);
	auto f1 = bgFade; f1.setAlpha(110);
	auto f2 = bgFade; f2.setAlpha(224);
	auto f3 = bgFade; f3.setAlpha(255);
	QLinearGradient bottomFade(0, rect.top(), 0, rect.bottom());
	bottomFade.setColorAt(0.0, f0);
	bottomFade.setColorAt(0.44, f0);
	bottomFade.setColorAt(0.68, f1);
	bottomFade.setColorAt(0.86, f2);
	bottomFade.setColorAt(1.0, f3);
	p.fillRect(rect, bottomFade);
	p.restore();
}

void ShowUserBadgeBox(
		not_null<Window::SessionController*> controller,
		not_null<UserData*> user,
		const RemoteProfileInfo &info) {
	const auto isSelf = user->isSelf();
	const auto isAura = IsPixelGramAuraUser(user);
	const auto isDev = IsPixelGramDeveloper(user);
	const auto isDonor = IsPixelGramDonor(user);
	const auto selfId = peerToUser(user->id).bare;
	const auto platformSuffix = FormatPlatformSuffix(user, info.platform);
	const auto badgeStyle = ResolveEffectiveBadgeStyle(user, info.badgeStyle);
	const auto showAsAura = isAura || (badgeStyle == u"aura"_q);
	const auto showAsDonor = !showAsAura && ((badgeStyle == u"donor"_q) || (!isDev && isDonor));
	const auto showAsDev = !showAsAura && ((badgeStyle == u"dev"_q) || (isDev && !showAsDonor));

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(style::ConvertScale(396));
		box->setTitle(rpl::single(showAsAura
			? Tr(u"✦ Аура PixelGram"_q, u"✦ PixelGram Aura"_q)
			: (showAsDonor
				? Tr(u"Саппортер PixelGram"_q, u"PixelGram Supporter"_q)
				: (showAsDev
					? Tr(u"Разработчик PixelGram"_q, u"PixelGram Developer"_q)
					: Tr(u"Значок PixelGram"_q, u"PixelGram Badge"_q)))));

		const auto emblem = box->addRow(
			object_ptr<Ui::RpWidget>(box),
			style::margins(16, 8, 16, 8));
		emblem->resize(style::ConvertScale(300), style::ConvertScale(72));
		emblem->paintRequest() | rpl::on_next([=] {
			QPainter p(emblem);
			const auto sz = style::ConvertScale(60);
			PaintPixelGramBadge(
				p,
				QRectF((emblem->width() - sz) / 2., (emblem->height() - sz) / 2., sz, sz),
				badgeStyle,
				false);
		}, emblem->lifetime());

		const auto msg = showAsAura
			? (u"ебать у него ауры.."_q + platformSuffix
				+ Tr(u"\n\nЭксклюзивный именной значок PixelGram."_q, u"\n\nExclusive custom PixelGram badge."_q))
			: (showAsDonor
				? (Tr(
					u"Поддержал(а) разработку PixelGram%1\n\nСпасибо за вклад в развитие открытого проекта!"_q,
					u"Supported PixelGram development%1\n\nThank you for helping this open-source project!"_q).arg(platformSuffix)
					+ (isDev
						? Tr(
							u"\n\nТакже является разработчиком клиента PixelGram."_q,
							u"\n\nAlso a developer of the PixelGram client."_q)
						: QString()))
				: (showAsDev
					? Tr(
						u"Создатель и разработчик PixelGram%1\n\nЭксклюзивный статус разработчика клиента PixelGram."_q,
						u"Creator & developer of PixelGram%1\n\nExclusive developer badge for the makers of PixelGram."_q).arg(platformSuffix)
					: Tr(
						u"Этот крутой чел юзает PixelGram%1\n\nЭксклюзивный значок доступен только пользователям клиента PixelGram."_q,
						u"This cool person uses PixelGram%1\n\nExclusive badge visible to PixelGram client users."_q).arg(platformSuffix)));
		box->addRow(
			object_ptr<Ui::FlatLabel>(box, rpl::single(msg), st::boxLabel),
			style::margins(20, 4, 20, 12));

		box->addButton(rpl::single(Tr(u"Канал"_q, u"Channel"_q)), [=] {
			box->closeBox();
			UrlClickHandler::Open(u"https://t.me/pixelgram4a"_q);
		});
		if (isSelf) {
			box->addLeftButton(rpl::single(Tr(u"Баннер"_q, u"Banner"_q)), [=] {
				box->closeBox();
				ShowProfileBannerBox(controller, selfId);
			});
		} else {
			box->addLeftButton(rpl::single(Tr(u"Поддержать"_q, u"Support"_q)), [=] {
				box->closeBox();
				ShowSupportProjectBox(controller);
			});
		}
		box->addButton(rpl::single(Tr(u"Закрыть"_q, u"Close"_q)), [=] {
			box->closeBox();
		});
	}));
}

void ShowSupportProjectBox(not_null<Window::SessionController*> controller) {
	const auto selfId = controller->session().userId().bare;
	const auto selfIdStr = QString::number(selfId);

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(style::ConvertScale(390));
		box->setTitle(rpl::single(Tr(u"Поддержать PixelGram"_q, u"Support PixelGram"_q)));

		const auto emblem = box->addRow(
			object_ptr<Ui::RpWidget>(box),
			style::margins(16, 6, 16, 6));
		emblem->resize(style::ConvertScale(358), style::ConvertScale(68));
		emblem->paintRequest() | rpl::on_next([=] {
			QPainter p(emblem);
			const auto sz = style::ConvertScale(56);
			PaintPixelGramBadge(
				p,
				QRectF((emblem->width() - sz) / 2., (emblem->height() - sz) / 2., sz, sz),
				u"donor"_q,
				false);
		}, emblem->lifetime());

		const auto text = Tr(
			u"Поддержка проекта полностью добровольная — все функции PixelGram остаются бесплатными и с открытым кодом.\n\n"
			"В знак благодарности выдаём:\n"
			"• Отдельный изумрудно-бирюзовый значок саппортера с сердечком ♥ рядом с ником\n"
			"• 4 эксклюзивных баннера: «Жидкое золото», «Королевский бархат», «Изумруд» и «Перламутр»\n\n"
			"USDT (TRC-20):\n%1\n\n"
			"После перевода пришли свой ID (%2) разработчику %3 — статус включится автоматически через облако без обновления клиента."_q,
			u"Supporting PixelGram is completely optional — all features stay free and open-source.\n\n"
			"As a thank-you you get:\n"
			"• Distinct emerald-teal supporter heart badge next to your name\n"
			"• 4 exclusive banners: Liquid Gold, Royal Velvet, Emerald Silk & Rose Pearl\n\n"
			"USDT (TRC-20):\n%1\n\n"
			"Send your Telegram ID (%2) to %3 after donating — status activates via cloud with no app update needed."_q)
			.arg(kDonateUsdtTrc20, selfIdStr, kSupportContactHandle);

		box->addRow(
			object_ptr<Ui::FlatLabel>(box, rpl::single(text), st::boxLabel),
			style::margins(20, 4, 20, 12));

		box->addButton(rpl::single(Tr(u"Скопировать USDT"_q, u"Copy USDT"_q)), [=] {
			if (const auto cb = QGuiApplication::clipboard()) {
				cb->setText(kDonateUsdtTrc20);
			}
			controller->showToast(Tr(u"Адрес USDT TRC-20 скопирован"_q, u"USDT TRC-20 address copied"_q));
		});
		box->addLeftButton(rpl::single(Tr(u"Написать @fuckswxgs"_q, u"Message @fuckswxgs"_q)), [=] {
			if (const auto cb = QGuiApplication::clipboard()) {
				cb->setText(selfIdStr);
			}
			controller->showToast(Tr(
				u"ID %1 скопирован — отправь его %2"_q,
				u"ID %1 copied — send it to %2"_q).arg(selfIdStr, kSupportContactHandle));
			UrlClickHandler::Open(kSupportContactUrl);
		});
		box->addButton(rpl::single(Tr(u"Закрыть"_q, u"Close"_q)), [=] {
			box->closeBox();
		});
	}));
}

void ShowProfileBannerBox(
		not_null<Window::SessionController*> controller,
		uint64 selfUserId,
		Fn<void()> onSaved) {
	struct DraftState {
		QString type;
		uint32 color1 = 0xFF98264E;
		uint32 color2 = 0xFF3E0019;
		QString pattern;
		QString localPath;
		QString badgeStyle;
		bool badgeEnabled = true;
		std::unique_ptr<QMovie> movie;
		Media::Clip::ReaderPointer mp4Clip;
		QSize mp4FrameSize;
	};
	SyncDonorsIfNeeded(false);
	const auto &cfg = CurrentConfig();
	const auto selfUser = controller->session().user();
	const auto isDev = IsPixelGramDeveloper(selfUser);
	const auto isDonorOrDev = CanUseDonorExclusive(selfUser);
	const auto draft = std::make_shared<DraftState>();
	draft->type = cfg.profileBannerType;
	draft->color1 = cfg.profileBannerColor;
	draft->color2 = cfg.profileBannerColor2;
	draft->pattern = cfg.profileBannerPattern.isEmpty() ? u"grid"_q : cfg.profileBannerPattern;
	draft->localPath = cfg.profileBannerLocalPath;
	draft->badgeStyle = cfg.pixelgramBadgeStyle;
	draft->badgeEnabled = cfg.pixelgramBadgeEnabled;

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(style::ConvertScale(390));
		box->setTitle(rpl::single(Tr(u"Баннер профиля PixelGram"_q, u"PixelGram Profile Banner"_q)));

		const auto preview = box->addRow(
			object_ptr<Ui::RpWidget>(box),
			style::margins(16, 4, 16, 10));
		preview->resize(style::ConvertScale(358), style::ConvertScale(148));

		const auto devTimer = preview->lifetime().make_state<QTimer>();
		devTimer->setInterval(33);
		QObject::connect(devTimer, &QTimer::timeout, preview, [preview] {
			preview->update();
		});

		const auto previewWeak = base::make_weak(preview);
		const auto draftWeak = std::weak_ptr<DraftState>(draft);
		box->boxClosing() | rpl::on_next([draft] {
			draft->movie.reset();
			draft->mp4Clip.reset();
		}, box->lifetime());

		const auto reloadMovie = [=] {
			draft->movie.reset();
			draft->mp4Clip.reset();
			draft->mp4FrameSize = QSize();
			if (draft->type == u"mp4"_q && !draft->localPath.isEmpty() && QFile::exists(draft->localPath)) {
				draft->mp4Clip = Media::Clip::MakeReader(
					draft->localPath,
					[draftWeak, previewWeak](Media::Clip::Notification notification) {
						const auto pWidget = previewWeak.get();
						const auto d = draftWeak.lock();
						if (!pWidget || !d || !d->mp4Clip) {
							return;
						}
						using namespace Media::Clip;
						if (notification == Notification::Reinit) {
							if (d->mp4Clip->state() == State::Error) {
								d->mp4Clip.setBad();
							} else if (d->mp4Clip->ready() && !d->mp4Clip->started()) {
								const auto w = std::max(1, d->mp4Clip->width());
								const auto h = std::max(1, d->mp4Clip->height());
								const auto scale = (w > 480) ? (480.0 / w) : 1.0;
								d->mp4FrameSize = QSize(
									std::max(1, int(std::round(w * scale))),
									std::max(1, int(std::round(h * scale))));
								d->mp4Clip->start({ .frame = d->mp4FrameSize });
							}
							pWidget->update();
						} else if (notification == Notification::Repaint) {
							if (!d->mp4Clip->currentDisplayed()) {
								pWidget->update();
							}
						}
					});
			} else if (draft->type == u"gif"_q && !draft->localPath.isEmpty() && QFile::exists(draft->localPath)) {
				draft->movie = std::make_unique<QMovie>(draft->localPath);
				if (draft->movie->isValid()) {
					QObject::connect(draft->movie.get(), &QMovie::frameChanged, preview, [preview] {
						preview->update();
					});
					draft->movie->start();
				}
			}
			const auto wantAnim = draft->type == u"pattern"_q
				&& (IsFreeAnimatedBannerPattern(draft->pattern)
					|| (isDev && IsDevBannerPattern(draft->pattern))
					|| (isDonorOrDev && IsDonorBannerPattern(draft->pattern)));
			if (wantAnim) {
				if (!devTimer->isActive()) devTimer->start();
			} else {
				devTimer->stop();
			}
			preview->update();
		};
		reloadMovie();

		preview->paintRequest() | rpl::on_next([=] {
			QPainter p(preview);
			PainterHighQualityEnabler hq(p);
			const auto r = preview->rect().adjusted(0, 0, -1, -1);
			QPainterPath clip;
			clip.addRoundedRect(QRectF(r), style::ConvertScale(18), style::ConvertScale(18));
			p.save();
			p.setClipPath(clip);
			p.fillRect(r, st::windowBgOver->c);

			RemoteProfileInfo info;
			info.bannerType = draft->type;
			info.bannerColor = draft->color1;
			info.bannerColor2 = draft->color2;
			info.bannerPattern = draft->pattern;
			info.bannerMediaPath = draft->localPath;
			QImage frame;
			if (draft->type == u"mp4"_q && draft->mp4Clip && draft->mp4Clip->started() && !draft->mp4FrameSize.isEmpty()) {
				frame = draft->mp4Clip->current({ .frame = draft->mp4FrameSize }, crl::now());
			} else if (draft->movie && draft->movie->isValid()) {
				frame = draft->movie->currentImage();
			}
			PaintProfileBanner(p, r, info, frame, 1.0, st::windowBg->c, isDev, isDonorOrDev);

			// Mini avatar + name + badge preview
			const auto avSz = style::ConvertScale(48);
			const auto avRect = QRect((r.width() - avSz) / 2, style::ConvertScale(16), avSz, avSz);
			p.setPen(QPen(QColor(255, 255, 255, 185), 2.));
			p.setBrush(QColor(40, 36, 42, 215));
			p.drawEllipse(avRect);
			p.setPen(Qt::white);
			auto f = st::semiboldFont->f;
			f.setPixelSize(std::max(style::ConvertScale(15), 1));
			p.setFont(f);
			p.drawText(avRect, Qt::AlignCenter, u"PG"_q);

			const auto nameText = u"PixelGram User"_q;
			const auto fm = QFontMetrics(f);
			const auto badgeSz = draft->badgeEnabled ? style::ConvertScale(18) : 0;
			const auto badgeGap = badgeSz ? style::ConvertScale(6) : 0;
			const auto nameW = fm.horizontalAdvance(nameText);
			const auto nameH = std::max(fm.height() + style::ConvertScale(2), style::ConvertScale(22));
			const auto totalW = nameW + badgeGap + badgeSz;
			const auto nx = (r.width() - totalW) / 2;
			const auto ny = avRect.bottom() + style::ConvertScale(10);
			p.setPen(st::windowFg->c);
			p.drawText(QRect(nx, ny, nameW + style::ConvertScale(6), nameH), Qt::AlignLeft | Qt::AlignVCenter, nameText);
			if (draft->badgeEnabled) {
				PaintPixelGramBadge(
					p,
					QRectF(nx + nameW + badgeGap, ny + (nameH - badgeSz) / 2., badgeSz, badgeSz),
					ResolveEffectiveBadgeStyle(selfUser, draft->badgeStyle),
					false);
			}

			auto subF = st::normalFont->f;
			subF.setPixelSize(std::max(style::ConvertScale(11), 1));
			p.setFont(subF);
			p.setPen(st::windowSubTextFg->c);
			p.drawText(
				QRect(style::ConvertScale(8), ny + nameH + style::ConvertScale(2), r.width() - style::ConvertScale(16), style::ConvertScale(18)),
				Qt::AlignCenter,
				Tr(u"Видно пользователям PixelGram"_q, u"Visible to PixelGram users"_q));
			p.restore();
		}, preview->lifetime());

		const auto typeVal = std::make_shared<rpl::variable<QString>>(BannerTypeTitle(draft->type));
		const auto patternVal = std::make_shared<rpl::variable<QString>>(BannerPatternTitle(draft->pattern));
		const auto badgeStyleVal = std::make_shared<rpl::variable<QString>>(BadgeStyleTitle(draft->badgeStyle));

		const auto pickMedia = [=] {
			const auto picked = QFileDialog::getOpenFileName(
				box.get(),
				Tr(u"Выберите картинку, GIF или MP4 для баннера"_q, u"Choose banner image, GIF, or MP4"_q),
				QString(),
				Tr(u"Изображения, GIF и MP4 (*.png *.jpg *.jpeg *.webp *.gif *.mp4)"_q, u"Images, GIF & MP4 (*.png *.jpg *.jpeg *.webp *.gif *.mp4)"_q));
			if (picked.isEmpty()) {
				return;
			}
			QString outPath, outType, outErr;
			if (!PrepareBannerMediaFile(picked, outPath, outType, outErr)) {
				controller->showToast(outErr);
				return;
			}
			draft->localPath = outPath;
			draft->type = outType;
			*typeVal = BannerTypeTitle(draft->type);
			reloadMovie();
		};

		const auto addChoiceRow = [&](const QString &label, rpl::producer<QString> val, Fn<void()> onClick) {
			const auto btn = box->addRow(
				object_ptr<Ui::SettingsButton>(box, rpl::single(label), st::settingsButtonNoIcon),
				style::margins(0, 0, 0, 0));
			const auto right = Ui::CreateChild<Ui::FlatLabel>(btn, std::move(val), st::defaultFlatLabel);
			right->setAttribute(Qt::WA_TransparentForMouseEvents);
			right->setTextColorOverride(st::windowSubTextFg->c);
			const auto layoutRight = [=] {
				const auto sz = btn->size();
				if (sz.isEmpty()) return;
				const auto maxW = std::max(sz.width() / 2 - style::ConvertScale(16), style::ConvertScale(80));
				const auto targetW = std::min(right->naturalWidth(), maxW);
				if (targetW > 0 && right->width() != targetW) {
					right->resizeToWidth(targetW);
				}
				right->moveToRight(
					style::ConvertScale(20),
					(sz.height() - right->height()) / 2,
					sz.width());
			};
			btn->sizeValue() | rpl::on_next([=](QSize) { layoutRight(); }, btn->lifetime());
			right->sizeValue() | rpl::on_next([=](QSize) { layoutRight(); }, btn->lifetime());
			btn->setClickedCallback(std::move(onClick));
			return btn;
		};

		addChoiceRow(Tr(u"Тип баннера"_q, u"Banner type"_q), typeVal->value(), [=] {
			controller->show(Box([=](not_null<Ui::GenericBox*> b) {
				b->setTitle(rpl::single(Tr(u"Тип баннера"_q, u"Banner type"_q)));
				const std::pair<QString, QString> opts[] = {
					{ u"none"_q, Tr(u"Нет (стандартный)"_q, u"None (default)"_q) },
					{ u"solid"_q, Tr(u"Однотонный цвет"_q, u"Solid color"_q) },
					{ u"pattern"_q, Tr(u"Узор / Градиент"_q, u"Pattern / Gradient"_q) },
					{ u"image"_q, Tr(u"Картинка (PNG/JPG/WebP)"_q, u"Image (PNG/JPG/WebP)"_q) },
					{ u"gif"_q, Tr(u"Анимированный GIF (до 650 КБ)"_q, u"Animated GIF (up to 650 KB)"_q) },
					{ u"mp4"_q, Tr(u"Видео MP4 (до 650 КБ)"_q, u"Video MP4 (up to 650 KB)"_q) },
				};
				auto cur = 0;
				for (int i = 0; i < 6; ++i) {
					if (opts[i].first == draft->type) cur = i;
				}
				const auto grp = std::make_shared<Ui::RadioenumGroup<int>>(cur);
				for (int i = 0; i < 6; ++i) {
					b->addRow(object_ptr<Ui::Radioenum<int>>(b, grp, i, opts[i].second, st::defaultBoxCheckbox));
				}
				grp->setChangedCallback([=](int idx) {
					b->closeBox();
					const auto chosen = opts[idx].first;
					if (chosen == u"image"_q || chosen == u"gif"_q || chosen == u"mp4"_q) {
						pickMedia();
					} else {
						draft->type = chosen;
						*typeVal = BannerTypeTitle(draft->type);
						reloadMovie();
					}
				});
				b->addButton(tr::lng_cancel(), [=] { b->closeBox(); });
			}));
		});

		addChoiceRow(Tr(u"Узор"_q, u"Pattern"_q), patternVal->value(), [=] {
			controller->show(Box([=](not_null<Ui::GenericBox*> b) {
				b->setTitle(rpl::single(Tr(u"Узор баннера"_q, u"Banner pattern"_q)));
				std::vector<QString> pats = { u"grid"_q, u"dots"_q, u"diagonal"_q, u"waves"_q, u"circles"_q, u"gradient"_q, u"free_sunset"_q, u"free_ocean"_q };
				if (isDonorOrDev) {
					pats.push_back(u"donor_gold"_q);
					pats.push_back(u"donor_velvet"_q);
					pats.push_back(u"donor_emerald"_q);
					pats.push_back(u"donor_pearl"_q);
				}
				if (isDev) {
					pats.push_back(u"dev_aurora"_q);
					pats.push_back(u"dev_blueprint"_q);
					pats.push_back(u"dev_prism"_q);
					pats.push_back(u"dev_matrix"_q);
					pats.push_back(u"dev_galaxy"_q);
					pats.push_back(u"dev_ember"_q);
					pats.push_back(u"dev_blackhole"_q);
				}
				auto cur = 0;
				for (int i = 0; i < int(pats.size()); ++i) if (pats[i] == draft->pattern) cur = i;
				const auto grp = std::make_shared<Ui::RadioenumGroup<int>>(cur);
				for (int i = 0; i < int(pats.size()); ++i) {
					b->addRow(object_ptr<Ui::Radioenum<int>>(b, grp, i, BannerPatternTitle(pats[i]), st::defaultBoxCheckbox));
				}
				grp->setChangedCallback([=](int idx) {
					b->closeBox();
					draft->pattern = pats[idx];
					draft->type = u"pattern"_q;
					*patternVal = BannerPatternTitle(draft->pattern);
					*typeVal = BannerTypeTitle(draft->type);
					reloadMovie();
				});
				b->addButton(tr::lng_cancel(), [=] { b->closeBox(); });
			}));
		});

		// Curated color swatches strip
		const auto swatchBar = box->addRow(
			object_ptr<Ui::RpWidget>(box),
			style::margins(16, 8, 16, 4));
		swatchBar->resize(style::ConvertScale(358), style::ConvertScale(40));
		static constexpr std::pair<uint32, uint32> kBannerPalettes[] = {
			{ 0xFF98264E, 0xFF3E0019 }, // Cherry
			{ 0xFF6750A4, 0xFF28194E }, // Lavender
			{ 0xFF1B5FA7, 0xFF0A2444 }, // Ocean
			{ 0xFF1B6D4F, 0xFF082B1E }, // Emerald
			{ 0xFF9E5A10, 0xFF3B1E04 }, // Amber
			{ 0xFF2A2A32, 0xFF121216 }, // Graphite
			{ 0xFFBE185D, 0xFF4C0519 }, // Rose
			{ 0xFF0F766E, 0xFF042F2E }, // Teal
		};
		swatchBar->setCursor(style::cur_pointer);
		swatchBar->paintRequest() | rpl::on_next([=] {
			QPainter p(swatchBar);
			PainterHighQualityEnabler hq(p);
			constexpr int kCount = int(std::size(kBannerPalettes));
			const auto sz = style::ConvertScale(28);
			const auto gap = std::max((swatchBar->width() - kCount * sz) / std::max(kCount - 1, 1), 4);
			for (int i = 0; i < kCount; ++i) {
				const auto r = QRect(i * (sz + gap), (swatchBar->height() - sz) / 2, sz, sz);
				QLinearGradient g(r.topLeft(), r.bottomRight());
				g.setColorAt(0.0, QColor::fromRgba(kBannerPalettes[i].first));
				g.setColorAt(1.0, QColor::fromRgba(kBannerPalettes[i].second));
				const auto sel = (draft->color1 == kBannerPalettes[i].first);
				p.setPen(sel ? QPen(st::windowActiveTextFg->c, 2.5) : QPen(QColor(255, 255, 255, 50), 1.));
				p.setBrush(g);
				p.drawEllipse(r.adjusted(2, 2, -2, -2));
			}
		}, swatchBar->lifetime());
		swatchBar->events() | rpl::on_next([=](not_null<QEvent*> ev) {
			if (ev->type() != QEvent::MouseButtonPress) return;
			const auto me = static_cast<QMouseEvent*>(ev.get());
			constexpr int kCount = int(std::size(kBannerPalettes));
			const auto sz = style::ConvertScale(28);
			const auto gap = std::max((swatchBar->width() - kCount * sz) / std::max(kCount - 1, 1), 4);
			const auto idx = std::clamp(me->pos().x() / std::max(sz + gap, 1), 0, kCount - 1);
			draft->color1 = kBannerPalettes[idx].first;
			draft->color2 = kBannerPalettes[idx].second;
			if (draft->type == u"none"_q || draft->type == u"image"_q || draft->type == u"gif"_q || draft->type == u"mp4"_q) {
				draft->type = u"pattern"_q;
				*typeVal = BannerTypeTitle(draft->type);
			}
			swatchBar->update();
			reloadMovie();
		}, swatchBar->lifetime());

		addChoiceRow(
			Tr(u"Выбрать картинку / GIF / MP4…"_q, u"Pick image / GIF / MP4…"_q),
			rpl::single(Tr(u"до 650 КБ"_q, u"max 650 KB"_q)),
			pickMedia);

		addChoiceRow(Tr(u"Стиль значка PixelGram"_q, u"PixelGram badge style"_q), badgeStyleVal->value(), [=] {
			controller->show(Box([=](not_null<Ui::GenericBox*> b) {
				b->setTitle(rpl::single(Tr(u"Стиль значка PixelGram"_q, u"PixelGram badge style"_q)));
				std::vector<QString> styles = { u"cherry"_q, u"accent"_q, u"mono"_q };
				if (isDonorOrDev) {
					styles.push_back(u"donor"_q);
				}
				if (isDev) {
					styles.push_back(u"dev"_q);
				}
				auto cur = 0;
				for (int i = 0; i < int(styles.size()); ++i) if (styles[i] == draft->badgeStyle) cur = i;
				const auto grp = std::make_shared<Ui::RadioenumGroup<int>>(cur);
				for (int i = 0; i < int(styles.size()); ++i) {
					b->addRow(object_ptr<Ui::Radioenum<int>>(b, grp, i, BadgeStyleTitle(styles[i]), st::defaultBoxCheckbox));
				}
				grp->setChangedCallback([=](int idx) {
					b->closeBox();
					draft->badgeStyle = styles[idx];
					*badgeStyleVal = BadgeStyleTitle(draft->badgeStyle);
					preview->update();
				});
				b->addButton(tr::lng_cancel(), [=] { b->closeBox(); });
			}));
		});

		addChoiceRow(
			Tr(u"Поддержать PixelGram"_q, u"Support PixelGram"_q),
			rpl::single(isDonorOrDev
				? Tr(u"✦ Активно"_q, u"✦ Active"_q)
				: Tr(u"✦ Значок и баннеры"_q, u"✦ Badge & banners"_q)),
			[=] { ShowSupportProjectBox(controller); });

		const auto badgeCheck = box->addRow(
			object_ptr<Ui::Checkbox>(
				box,
				Tr(u"Показывать значок PixelGram у ника"_q, u"Show PixelGram badge next to name"_q),
				draft->badgeEnabled,
				st::defaultBoxCheckbox),
			style::margins(16, 8, 16, 6));
		badgeCheck->checkedChanges() | rpl::on_next([=](bool v) {
			draft->badgeEnabled = v;
			preview->update();
		}, box->lifetime());

		box->addButton(rpl::single(Tr(u"Сохранить"_q, u"Save"_q)), [=] {
			auto &c = CurrentConfig();
			c.profileBannerType = draft->type;
			c.profileBannerColor = draft->color1;
			c.profileBannerColor2 = draft->color2;
			c.profileBannerPattern = draft->pattern;
			c.profileBannerLocalPath = draft->localPath;
			c.pixelgramBadgeStyle = draft->badgeStyle;
			c.pixelgramBadgeEnabled = draft->badgeEnabled;
			SaveConfig();
			SyncSelfProfileToCloud(selfUserId);
			controller->showToast(Tr(u"Баннер профиля сохранён"_q, u"Profile banner saved"_q));
			if (onSaved) onSaved();
			box->closeBox();
		});
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

// ============================================================================
// Auto-Reply (Автоответчик) Engine
// ============================================================================
namespace {

QStringList SplitAutoReplyTokens(const QString &raw) {
	QStringList out;
	const auto parts = raw.split(QRegularExpression(u"[,;\r\n]+"_q), Qt::SkipEmptyParts);
	for (const auto &p : parts) {
		const auto t = p.trimmed();
		if (!t.isEmpty()) {
			out.push_back(t);
		}
	}
	return out;
}

bool MatchesSchedule(const Config::AutoReplyRule &rule, const QDateTime &now) {
	if (!rule.scheduleEnabled) {
		return true;
	}
	const auto mask = (rule.daysMask & 127) ? (rule.daysMask & 127) : 127;
	const auto dow = now.date().dayOfWeek(); // 1=Mon .. 7=Sun
	const auto todayBit = 1 << (dow - 1);
	const auto yesterdayBit = 1 << ((dow + 5) % 7);
	const auto curMin = now.time().hour() * 60 + now.time().minute();
	const auto start = std::clamp(rule.startMinute, 0, 1439);
	const auto end = std::clamp(rule.endMinute, 0, 1439);

	if (start == end) {
		return (mask & todayBit) != 0;
	}
	if (start < end) {
		return ((mask & todayBit) != 0) && (curMin >= start && curMin < end);
	}
	// Overnight range (e.g., 23:00 -> 08:00)
	if (curMin >= start) {
		return (mask & todayBit) != 0;
	}
	if (curMin < end) {
		return (mask & yesterdayBit) != 0;
	}
	return false;
}

bool MatchesUserList(const UserData *user, const QString &usersSpec) {
	if (!user) {
		return false;
	}
	const auto uidStr = QString::number(peerToUser(user->id).bare);
	QStringList handles;
	if (const auto u = user->username().trimmed().toLower(); !u.isEmpty()) {
		handles.push_back(u);
	}
	for (const auto &extra : user->usernames()) {
		const auto e = extra.trimmed().toLower();
		if (!e.isEmpty() && !handles.contains(e)) {
			handles.push_back(e);
		}
	}
	const auto tokens = SplitAutoReplyTokens(usersSpec);
	for (auto token : tokens) {
		// Also support whitespace-separated tokens inside a line
		const auto subTokens = token.split(QRegularExpression(u"\\s+"_q), Qt::SkipEmptyParts);
		for (auto sub : subTokens) {
			while (sub.startsWith(u'@')) {
				sub.remove(0, 1);
			}
			const auto norm = sub.trimmed().toLower();
			if (norm.isEmpty()) {
				continue;
			}
			if (norm == uidStr) {
				return true;
			}
			if (handles.contains(norm)) {
				return true;
			}
		}
	}
	return false;
}

bool MatchesUser(const Config::AutoReplyRule &rule, const UserData *user) {
	if (rule.userMode == 0) {
		return true;
	}
	const auto listed = MatchesUserList(user, rule.users);
	return (rule.userMode == 1) ? listed : !listed;
}

bool MatchesContent(const Config::AutoReplyRule &rule, const QString &incomingText) {
	if (rule.matchMode == 0) {
		return true;
	}
	const auto text = incomingText.trimmed();
	if (text.isEmpty()) {
		return false;
	}
	const auto keywords = SplitAutoReplyTokens(rule.keywords);
	if (keywords.isEmpty()) {
		return true;
	}
	for (const auto &kw : keywords) {
		if (rule.matchMode == 1) {
			if (text.contains(kw, Qt::CaseInsensitive)) {
				return true;
			}
		} else if (rule.matchMode == 2) {
			if (text.compare(kw, Qt::CaseInsensitive) == 0) {
				return true;
			}
		}
	}
	return false;
}

QString ExpandAutoReplyPlaceholders(
		const QString &templ,
		const UserData *user,
		const QDateTime &now) {
	QString out = templ;
	QString name = user ? user->firstName.trimmed() : QString();
	if (name.isEmpty() && user) {
		name = user->name().trimmed();
	}
	out.replace(u"{name}"_q, name, Qt::CaseInsensitive);
	out.replace(u"{time}"_q, now.time().toString(u"HH:mm"_q), Qt::CaseInsensitive);
	return out.trimmed();
}

} // namespace

QString FormatAutoReplyTime(int minuteOfDay) {
	const auto m = std::clamp(minuteOfDay, 0, 1439);
	return u"%1:%2"_q
		.arg(m / 60, 2, 10, QLatin1Char('0'))
		.arg(m % 60, 2, 10, QLatin1Char('0'));
}

int ParseAutoReplyTime(const QString &text, int fallbackMinute) {
	const auto t = text.trimmed();
	const auto m = QRegularExpression(u"^(\\d{1,2})\\s*[:.,\\-]\\s*(\\d{1,2})$"_q).match(t);
	if (!m.hasMatch()) {
		return std::clamp(fallbackMinute, 0, 1439);
	}
	const auto hh = m.captured(1).toInt();
	const auto mm = m.captured(2).toInt();
	if (hh < 0 || hh > 23 || mm < 0 || mm > 59) {
		return std::clamp(fallbackMinute, 0, 1439);
	}
	return hh * 60 + mm;
}

QString FormatAutoReplyDays(int daysMask) {
	const auto mask = (daysMask & 127) ? (daysMask & 127) : 127;
	if (mask == 127) {
		return Tr(u"Каждый день"_q, u"Every day"_q);
	}
	if (mask == 31) {
		return Tr(u"Будни (Пн–Пт)"_q, u"Weekdays (Mon–Fri)"_q);
	}
	if (mask == 96) {
		return Tr(u"Выходные (Сб–Вс)"_q, u"Weekends (Sat–Sun)"_q);
	}
	static const char *kRu[] = { "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс" };
	static const char *kEn[] = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
	const auto ru = IsRussian();
	QStringList list;
	for (int i = 0; i < 7; ++i) {
		if (mask & (1 << i)) {
			list.push_back(QString::fromUtf8(ru ? kRu[i] : kEn[i]));
		}
	}
	return list.join(u", "_q);
}

QString FormatAutoReplyRuleSummary(const Config::AutoReplyRule &rule) {
	QStringList parts;
	if (rule.scheduleEnabled) {
		parts.push_back(
			FormatAutoReplyTime(rule.startMinute)
			+ u"–"_q
			+ FormatAutoReplyTime(rule.endMinute)
			+ ((rule.daysMask & 127) != 127
				? (u" ("_q + FormatAutoReplyDays(rule.daysMask) + u")"_q)
				: QString()));
	} else {
		parts.push_back(Tr(u"Всегда"_q, u"Always"_q));
	}
	if (rule.userMode == 1) {
		const auto cnt = SplitAutoReplyTokens(rule.users).size();
		parts.push_back(Tr(u"Только: %1"_q, u"Only: %1"_q).arg(cnt));
	} else if (rule.userMode == 2) {
		const auto cnt = SplitAutoReplyTokens(rule.users).size();
		parts.push_back(Tr(u"Кроме: %1"_q, u"Except: %1"_q).arg(cnt));
	} else {
		parts.push_back(Tr(u"Все ЛС"_q, u"All DMs"_q));
	}
	if (rule.matchMode == 1) {
		parts.push_back(Tr(u"Слова: "_q, u"Contains: "_q) + rule.keywords.left(24));
	} else if (rule.matchMode == 2) {
		parts.push_back(Tr(u"Точно: "_q, u"Exact: "_q) + rule.keywords.left(24));
	} else {
		parts.push_back(Tr(u"Любой текст"_q, u"Any text"_q));
	}
	return parts.join(u" • "_q);
}

void HandleIncomingAutoReply(HistoryItem *item) {
	const auto &cfg = CurrentConfig();
	if (!cfg.autoReplyEnabled || !item || item->out() || cfg.autoReplyRules.empty()) {
		return;
	}
	const auto history = item->history();
	if (!history) {
		return;
	}
	const auto peer = history->peer;
	if (!peer || !peer->isUser()) {
		return;
	}
	const auto user = peer->asUser();
	if (!user || user->isSelf() || user->isServiceUser() || user->isNotificationsUser()) {
		return;
	}
	if (cfg.autoReplyIgnoreBots && user->isBot()) {
		return;
	}
	if (cfg.autoReplyIgnoreMuted && peer->owner().notifySettings().isMuted(peer)) {
		return;
	}

	// Only react to fresh real-time messages (<= 90 seconds old) so reconnect/backfill never triggers auto-replies.
	const auto nowUtc = QDateTime::currentSecsSinceEpoch();
	const auto msgDate = int64(item->date());
	if (msgDate <= 0 || std::abs(nowUtc - msgDate) > 90) {
		return;
	}

	const auto selfUid = peer->session().userId().bare;
	const auto peerIdVal = peer->id.value;
	const auto msgIdVal = item->id.bare;

	// Deduplicate same message
	static QSet<QString> gProcessedMsgs;
	const auto msgKey = u"%1:%2:%3"_q.arg(selfUid).arg(peerIdVal).arg(msgIdVal);
	if (gProcessedMsgs.contains(msgKey)) {
		return;
	}
	if (gProcessedMsgs.size() > 2048) {
		gProcessedMsgs.clear();
	}
	gProcessedMsgs.insert(msgKey);

	// Hard 3-second per-peer anti-loop throttle
	static QHash<QString, int64> gLastPeerReplyMs;
	static QHash<QString, int64> gLastRuleReplyMs;
	const auto nowMs = QDateTime::currentMSecsSinceEpoch();
	const auto peerKey = u"%1:%2"_q.arg(selfUid).arg(peerIdVal);
	if (const auto it = gLastPeerReplyMs.constFind(peerKey);
		it != gLastPeerReplyMs.constEnd() && (nowMs - it.value()) < 3000) {
		return;
	}

	const auto nowLocal = QDateTime::currentDateTime();
	const auto incomingText = item->originalText().text;
	const auto cooldownMs = int64(std::clamp(cfg.autoReplyCooldownMinutes, 0, 1440)) * 60LL * 1000LL;

	const Config::AutoReplyRule *matchedRule = nullptr;
	QString resolvedReply;
	for (const auto &rule : cfg.autoReplyRules) {
		if (!rule.enabled) {
			continue;
		}
		const auto trimmedReply = rule.replyText.trimmed();
		if (trimmedReply.isEmpty()) {
			continue;
		}
		if (!MatchesSchedule(rule, nowLocal)) {
			continue;
		}
		if (!MatchesUser(rule, user)) {
			continue;
		}
		if (!MatchesContent(rule, incomingText)) {
			continue;
		}
		const auto ruleKey = u"%1:%2:%3"_q.arg(selfUid).arg(peerIdVal).arg(rule.id);
		if (cooldownMs > 0) {
			if (const auto it = gLastRuleReplyMs.constFind(ruleKey);
				it != gLastRuleReplyMs.constEnd() && (nowMs - it.value()) < cooldownMs) {
				continue;
			}
		}
		const auto expanded = ExpandAutoReplyPlaceholders(trimmedReply, user, nowLocal);
		if (expanded.isEmpty()) {
			continue;
		}
		// Anti-loop: don't echo back if incoming message equals our own auto-reply text
		if (incomingText.trimmed().compare(expanded, Qt::CaseInsensitive) == 0) {
			continue;
		}
		matchedRule = &rule;
		resolvedReply = expanded;
		break;
	}

	if (!matchedRule || resolvedReply.isEmpty()) {
		return;
	}

	gLastPeerReplyMs[peerKey] = nowMs;
	gLastRuleReplyMs[u"%1:%2:%3"_q.arg(selfUid).arg(peerIdVal).arg(matchedRule->id)] = nowMs;

	const auto delayMs = std::clamp(cfg.autoReplyDelaySeconds, 0, 60) * 1000;
	const auto quoteMsg = cfg.autoReplyQuoteMessage;
	const auto targetPeerId = peer->id;
	const auto targetMsgId = item->fullId();

	auto doSend = [=] {
		if (!Core::IsAppLaunched()) {
			return;
		}
		Main::Session *targetSession = nullptr;
		for (const auto &account : Core::App().domain().orderedAccounts()) {
			if (account->sessionExists() && account->session().userId().bare == selfUid) {
				targetSession = &account->session();
				break;
			}
		}
		if (!targetSession) {
			return;
		}
		const auto h = targetSession->data().history(targetPeerId);
		if (!h) {
			return;
		}
		auto action = Api::SendAction(h);
		action.clearDraft = false;
		if (quoteMsg && targetMsgId) {
			action.replyTo.messageId = targetMsgId;
		}
		auto message = Api::MessageToSend(std::move(action));
		message.textWithTags = { resolvedReply, {} };
		targetSession->api().sendMessage(std::move(message));
	};

	if (delayMs <= 0) {
		QTimer::singleShot(100, qApp, std::move(doSend));
	} else {
		QTimer::singleShot(delayMs, qApp, std::move(doSend));
	}
}

// ============================================================================
// Local Unlimited Pinned Chats (beyond Telegram's server pin limit)
// ============================================================================
namespace {

QString LocalPinnedFilePath() {
	return QFileInfo(ConfigFilePath()).absolutePath() + u"/local_pinned_chats.json"_q;
}

QHash<QString, QVector<uint64>> gLocalPinnedMap;
bool gLocalPinnedLoaded = false;

void EnsureLocalPinnedLoaded() {
	if (gLocalPinnedLoaded) {
		return;
	}
	gLocalPinnedLoaded = true;
	QFile f(LocalPinnedFilePath());
	if (!f.open(QIODevice::ReadOnly)) {
		return;
	}
	const auto doc = QJsonDocument::fromJson(f.readAll());
	f.close();
	if (!doc.isObject()) {
		return;
	}
	const auto obj = doc.object();
	for (auto it = obj.constBegin(); it != obj.constEnd(); ++it) {
		if (!it.value().isArray()) continue;
		QVector<uint64> list;
		for (const auto &v : it.value().toArray()) {
			bool ok = false;
			const auto pid = v.toString().toULongLong(&ok);
			if (ok && pid != 0 && !list.contains(pid)) {
				list.push_back(pid);
			}
		}
		if (!list.isEmpty()) {
			gLocalPinnedMap.insert(it.key(), std::move(list));
		}
	}
}

void SaveLocalPinnedFile() {
	QJsonObject obj;
	for (auto it = gLocalPinnedMap.constBegin(); it != gLocalPinnedMap.constEnd(); ++it) {
		if (it.value().isEmpty()) continue;
		QJsonArray arr;
		for (const auto pid : it.value()) {
			arr.append(QString::number(pid));
		}
		obj.insert(it.key(), arr);
	}
	QSaveFile f(LocalPinnedFilePath());
	if (f.open(QIODevice::WriteOnly)) {
		const auto data = QJsonDocument(obj).toJson(QJsonDocument::Indented);
		if (f.write(data) == data.size()) {
			f.commit();
		}
	}
}

QString LocalPinnedKey(uint64 selfUid, int folderId) {
	return u"%1:%2"_q.arg(selfUid).arg(folderId);
}

} // namespace

bool IsLocalPinnedChat(uint64 selfUid, int folderId, uint64 peerId) {
	EnsureLocalPinnedLoaded();
	const auto it = gLocalPinnedMap.constFind(LocalPinnedKey(selfUid, folderId));
	return (it != gLocalPinnedMap.constEnd()) && it.value().contains(peerId);
}

void SetLocalPinnedChat(uint64 selfUid, int folderId, uint64 peerId, bool pinned) {
	EnsureLocalPinnedLoaded();
	const auto key = LocalPinnedKey(selfUid, folderId);
	auto &list = gLocalPinnedMap[key];
	list.removeAll(peerId);
	if (pinned) {
		list.prepend(peerId);
	} else if (list.isEmpty()) {
		gLocalPinnedMap.remove(key);
	}
	SaveLocalPinnedFile();
}

QVector<uint64> GetLocalPinnedChats(uint64 selfUid, int folderId) {
	EnsureLocalPinnedLoaded();
	return gLocalPinnedMap.value(LocalPinnedKey(selfUid, folderId));
}

namespace {

constexpr int kDmStreakMaxDaysKeep = 420;
constexpr int64 kDmStreakMinTimestampSec = 1400000000LL;
constexpr int kDmStreakFetchLimit = 100;
constexpr int kDmStreakMaxStepsPerPeer = 420;
constexpr int kDmStreakMaxQueuePeers = 40;
constexpr int kDmStreakStepDelayMs = 300;

struct DmStreakRecord {
	std::set<int> days;
	int resolvedAtDay = 0;
};

struct DmStreakResolveTask {
	base::weak_ptr<Main::Session> session;
	PeerId peerId;
	uint64 selfUid = 0;
	uint64 peerUid = 0;
	QString key;
};

QMutex gDmStreakMutex;
bool gDmStreakLoaded = false;
bool gDmStreakSaveScheduled = false;
std::unordered_map<QString, DmStreakRecord> gDmStreakRecords;

std::deque<DmStreakResolveTask> gDmStreakQueue;
std::unordered_set<QString> gDmStreakQueuedKeys;
bool gDmStreakResolverRunning = false;
bool gDmStreakFloodStopped = false;

[[nodiscard]] QString DmStreaksFilePath() {
	return cWorkingDir() + u"tdata/pixelgram_streaks_v3.json"_q;
}

[[nodiscard]] bool IsStreakExcludedPeer(uint64 peerUid) {
	return (peerUid == 0)
		|| (peerUid == 777000ULL)
		|| (peerUid == 42777ULL)
		|| (peerUid == 333000ULL);
}

[[nodiscard]] int LocalEpochDayFromUnix(int64 dateSec) {
	static const qint64 kEpochJulianDay = QDate(1970, 1, 1).toJulianDay();
	const auto localDate = QDateTime::fromSecsSinceEpoch(dateSec).date();
	return int(localDate.toJulianDay() - kEpochJulianDay);
}

[[nodiscard]] int TodayLocalEpochDay() {
	static const qint64 kEpochJulianDay = QDate(1970, 1, 1).toJulianDay();
	return int(QDate::currentDate().toJulianDay() - kEpochJulianDay);
}

[[nodiscard]] int64 UnixStartOfLocalDay(int epochDay) {
	static const qint64 kEpochJulianDay = QDate(1970, 1, 1).toJulianDay();
	const auto d = QDate::fromJulianDay(kEpochJulianDay + epochDay);
	return QDateTime(d, QTime(0, 0, 0)).toSecsSinceEpoch();
}

void EnsureDmStreaksLoadedLocked() {
	if (gDmStreakLoaded) {
		return;
	}
	gDmStreakLoaded = true;
	QFile f(DmStreaksFilePath());
	if (!f.open(QIODevice::ReadOnly)) {
		return;
	}
	const auto doc = QJsonDocument::fromJson(f.readAll());
	f.close();
	if (!doc.isObject()) {
		return;
	}
	const auto minDay = TodayLocalEpochDay() - kDmStreakMaxDaysKeep;
	const auto obj = doc.object();
	for (auto it = obj.constBegin(); it != obj.constEnd(); ++it) {
		if (!it.value().isObject()) {
			continue;
		}
		const auto recObj = it.value().toObject();
		DmStreakRecord rec;
		rec.resolvedAtDay = recObj.value(u"r"_q).toInt(0);
		for (const auto &v : recObj.value(u"d"_q).toArray()) {
			const auto d = v.toInt(0);
			if (d >= minDay) {
				rec.days.insert(d);
			}
		}
		if (!rec.days.empty() || rec.resolvedAtDay >= minDay) {
			gDmStreakRecords.emplace(it.key(), std::move(rec));
		}
	}
}

void FlushDmStreaksNow() {
	QJsonObject obj;
	{
		QMutexLocker lock(&gDmStreakMutex);
		gDmStreakSaveScheduled = false;
		const auto minDay = TodayLocalEpochDay() - kDmStreakMaxDaysKeep;
		for (auto it = gDmStreakRecords.begin(); it != gDmStreakRecords.end(); ) {
			auto &days = it->second.days;
			while (!days.empty() && *days.begin() < minDay) {
				days.erase(days.begin());
			}
			if (days.empty() && it->second.resolvedAtDay < minDay) {
				it = gDmStreakRecords.erase(it);
				continue;
			}
			QJsonArray arr;
			for (const auto d : days) {
				arr.append(d);
			}
			QJsonObject recObj;
			recObj.insert(u"d"_q, arr);
			if (it->second.resolvedAtDay > 0) {
				recObj.insert(u"r"_q, it->second.resolvedAtDay);
			}
			obj.insert(it->first, recObj);
			++it;
		}
	}
	QSaveFile f(DmStreaksFilePath());
	if (f.open(QIODevice::WriteOnly)) {
		const auto data = QJsonDocument(obj).toJson(QJsonDocument::Compact);
		if (f.write(data) == data.size()) {
			f.commit();
		}
	}
}

void ScheduleDmStreaksSaveLocked() {
	if (gDmStreakSaveScheduled || !qApp) {
		return;
	}
	gDmStreakSaveScheduled = true;
	QMetaObject::invokeMethod(qApp, [] {
		QTimer::singleShot(2500, [] {
			FlushDmStreaksNow();
		});
	}, Qt::QueuedConnection);
}

[[nodiscard]] QString DmStreakKey(uint64 selfUid, uint64 peerUid) {
	return u"%1_%2"_q.arg(selfUid).arg(peerUid);
}

void NotifyDmStreakPeerUi(Main::Session *session, PeerId peerId) {
	if (!session) {
		return;
	}
	if (const auto history = session->data().historyLoaded(peerId)) {
		history->updateChatListEntryPostponed();
	}
	if (const auto user = session->data().userLoaded(peerToUser(peerId))) {
		session->changes().peerUpdated(user, Data::PeerUpdate::Flag::OnlineStatus);
	}
}

void RunNextDmStreakResolve();

void FinishDmStreakTask(const QString &key, bool markResolved, int resolvedDay) {
	{
		QMutexLocker lock(&gDmStreakMutex);
		if (markResolved) {
			EnsureDmStreaksLoadedLocked();
			gDmStreakRecords[key].resolvedAtDay = resolvedDay;
			ScheduleDmStreaksSaveLocked();
		}
	}
	QTimer::singleShot(kDmStreakStepDelayMs, [] {
		RunNextDmStreakResolve();
	});
}

void ContinueDmStreakResolve(
		DmStreakResolveTask task,
		int step,
		int fallbackOffsetId) {
	if (gDmStreakFloodStopped) {
		gDmStreakResolverRunning = false;
		return;
	}
	const auto session = task.session.get();
	if (!session) {
		FinishDmStreakTask(task.key, false, 0);
		return;
	}
	const auto user = session->data().userLoaded(peerToUser(task.peerId));
	if (!user
		|| user->isSelf()
		|| user->isBot()
		|| user->isInaccessible()
		|| user->isServiceUser()) {
		FinishDmStreakTask(task.key, false, 0);
		return;
	}
	const auto today = TodayLocalEpochDay();
	int prevCursor = today;
	int offsetId = 0;
	int offsetDate = 0;
	auto alreadyResolved = false;
	{
		QMutexLocker lock(&gDmStreakMutex);
		EnsureDmStreaksLoadedLocked();
		const auto &rec = gDmStreakRecords[task.key];
		if (rec.resolvedAtDay >= today - 1) {
			alreadyResolved = true;
		} else {
			const auto hasToday = rec.days.contains(today);
			const auto hasYesterday = rec.days.contains(today - 1);
			if (fallbackOffsetId > 0) {
				prevCursor = hasToday ? today : (hasYesterday ? (today - 1) : today);
				while (rec.days.contains(prevCursor)) {
					--prevCursor;
				}
				offsetId = fallbackOffsetId;
				offsetDate = 0;
			} else if (hasToday) {
				prevCursor = today;
				while (rec.days.contains(prevCursor)) {
					--prevCursor;
				}
				offsetDate = int(UnixStartOfLocalDay(prevCursor + 1));
			} else if (hasYesterday && step > 0) {
				prevCursor = today - 1;
				while (rec.days.contains(prevCursor)) {
					--prevCursor;
				}
				offsetDate = int(UnixStartOfLocalDay(prevCursor + 1));
			} else {
				// Probe latest messages first to verify today / yesterday.
				prevCursor = today;
				offsetId = 0;
				offsetDate = 0;
			}
		}
	}
	if (alreadyResolved) {
		FinishDmStreakTask(task.key, false, 0);
		return;
	}

	if (prevCursor < today - kDmStreakMaxDaysKeep || step >= kDmStreakMaxStepsPerPeer) {
		FinishDmStreakTask(task.key, true, today);
		return;
	}

	session->api().request(MTPmessages_GetHistory(
		user->input(),
		MTP_int(offsetId),
		MTP_int(offsetDate),
		MTP_int(0),
		MTP_int(kDmStreakFetchLimit),
		MTP_int(0),
		MTP_int(0),
		MTP_long(0)
	)).done([=](const MTPmessages_Messages &result) {
		const QVector<MTPMessage> *msgs = nullptr;
		result.match([&](const MTPDmessages_messages &d) {
			msgs = &d.vmessages().v;
		}, [&](const MTPDmessages_messagesSlice &d) {
			msgs = &d.vmessages().v;
		}, [&](const MTPDmessages_channelMessages &d) {
			msgs = &d.vmessages().v;
		}, [&](const MTPDmessages_messagesNotModified &) {
		});

		const auto msgCount = msgs ? int(msgs->size()) : 0;
		auto oldestId = 0;
		auto oldestDay = std::numeric_limits<int>::max();
		auto anyNewDays = false;
		const auto minDay = today - kDmStreakMaxDaysKeep;
		auto newCursor = today;
		auto hasActive = false;

		{
			QMutexLocker lock(&gDmStreakMutex);
			EnsureDmStreaksLoadedLocked();
			auto &rec = gDmStreakRecords[task.key];
			if (msgs) {
				for (const auto &m : *msgs) {
					if (m.type() == mtpc_message) {
						const auto &md = m.c_message();
						const auto mid = md.vid().v;
						const auto dateSec = int64(md.vdate().v);
						if (dateSec >= kDmStreakMinTimestampSec) {
							const auto day = LocalEpochDayFromUnix(dateSec);
							if (day < oldestDay) {
								oldestDay = day;
							}
							if (oldestId == 0 || mid < oldestId) {
								oldestId = mid;
							}
							if (day >= minDay && day <= today + 1) {
								if (rec.days.insert(day).second) {
									anyNewDays = true;
								}
							}
						}
					} else if (m.type() == mtpc_messageService) {
						const auto &md = m.c_messageService();
						const auto mid = md.vid().v;
						const auto dateSec = int64(md.vdate().v);
						if (dateSec >= kDmStreakMinTimestampSec) {
							const auto day = LocalEpochDayFromUnix(dateSec);
							if (day < oldestDay) {
								oldestDay = day;
							}
							if (oldestId == 0 || mid < oldestId) {
								oldestId = mid;
							}
						}
					}
				}
			}
			const auto hasToday = rec.days.contains(today);
			const auto hasYesterday = rec.days.contains(today - 1);
			hasActive = hasToday || hasYesterday;
			if (hasActive) {
				newCursor = hasToday ? today : (today - 1);
				while (rec.days.contains(newCursor)) {
					--newCursor;
				}
			}
			if (anyNewDays) {
				while (!rec.days.empty() && *rec.days.begin() < minDay) {
					rec.days.erase(rec.days.begin());
				}
				ScheduleDmStreaksSaveLocked();
			}
		}

		if (anyNewDays) {
			NotifyDmStreakPeerUi(task.session.get(), task.peerId);
		}

		const auto confirmedGap = (oldestDay < newCursor) || (msgCount < kDmStreakFetchLimit);
		const auto done = (msgCount == 0)
			|| !hasActive
			|| (newCursor < minDay)
			|| (step + 1 >= kDmStreakMaxStepsPerPeer)
			|| ((offsetDate > 0 || step > 0) && newCursor >= prevCursor && confirmedGap)
			|| (step == 0 && offsetDate == 0 && confirmedGap);

		if (done) {
			NotifyDmStreakPeerUi(task.session.get(), task.peerId);
			FinishDmStreakTask(task.key, true, today);
			return;
		}

		auto nextFallbackId = 0;
		if (newCursor >= prevCursor) {
			if (oldestId > 0 && oldestId != fallbackOffsetId) {
				nextFallbackId = oldestId;
			} else {
				FinishDmStreakTask(task.key, true, today);
				return;
			}
		}

		QTimer::singleShot(kDmStreakStepDelayMs, [=] {
			ContinueDmStreakResolve(task, step + 1, nextFallbackId);
		});
	}).fail([=](const MTP::Error &error) {
		if (error.type().startsWith(u"FLOOD_WAIT_"_q)) {
			gDmStreakFloodStopped = true;
			gDmStreakQueue.clear();
			gDmStreakResolverRunning = false;
			return;
		}
		FinishDmStreakTask(task.key, false, 0);
	}).send();
}

void RunNextDmStreakResolve() {
	if (gDmStreakFloodStopped || gDmStreakQueue.empty()) {
		gDmStreakResolverRunning = false;
		return;
	}
	gDmStreakResolverRunning = true;
	auto task = std::move(gDmStreakQueue.front());
	gDmStreakQueue.pop_front();
	ContinueDmStreakResolve(std::move(task), 0, 0);
}

} // namespace

void RecordDmStreakMessage(uint64 selfUid, uint64 peerUid, int64 dateSec) {
	if (selfUid == 0
		|| peerUid == 0
		|| selfUid == peerUid
		|| IsStreakExcludedPeer(peerUid)
		|| dateSec < kDmStreakMinTimestampSec) {
		return;
	}
	const auto day = LocalEpochDayFromUnix(dateSec);
	const auto today = TodayLocalEpochDay();
	if (day < today - kDmStreakMaxDaysKeep || day > today + 1) {
		return;
	}
	QMutexLocker lock(&gDmStreakMutex);
	EnsureDmStreaksLoadedLocked();
	auto &days = gDmStreakRecords[DmStreakKey(selfUid, peerUid)].days;
	if (days.insert(day).second) {
		const auto minDay = today - kDmStreakMaxDaysKeep;
		while (!days.empty() && *days.begin() < minDay) {
			days.erase(days.begin());
		}
		ScheduleDmStreaksSaveLocked();
	}
}

void MaybeResolveDmStreak(
		not_null<Main::Session*> session,
		not_null<UserData*> user,
		int64 hintDateSec) {
	if (!CurrentConfig().dmStreaksEnabled
		|| gDmStreakFloodStopped
		|| user->isSelf()
		|| user->isBot()
		|| user->isInaccessible()
		|| user->isServiceUser()) {
		return;
	}
	const auto selfUid = session->userId().bare;
	const auto peerUid = peerToUser(user->id).bare;
	if (selfUid == 0
		|| peerUid == 0
		|| selfUid == peerUid
		|| IsStreakExcludedPeer(peerUid)) {
		return;
	}
	const auto key = DmStreakKey(selfUid, peerUid);
	if (gDmStreakQueuedKeys.contains(key)) {
		return;
	}
	const auto today = TodayLocalEpochDay();
	{
		QMutexLocker lock(&gDmStreakMutex);
		EnsureDmStreaksLoadedLocked();
		const auto it = gDmStreakRecords.find(key);
		if (it != gDmStreakRecords.end() && it->second.resolvedAtDay >= today - 1) {
			return;
		}
		auto active = (it != gDmStreakRecords.end())
			&& (it->second.days.contains(today) || it->second.days.contains(today - 1));
		if (!active && hintDateSec >= kDmStreakMinTimestampSec) {
			const auto hintDay = LocalEpochDayFromUnix(hintDateSec);
			active = (hintDay >= today - 1 && hintDay <= today + 1);
		}
		if (!active) {
			return;
		}
	}
	if (int(gDmStreakQueuedKeys.size()) >= kDmStreakMaxQueuePeers) {
		return;
	}
	gDmStreakQueuedKeys.insert(key);
	gDmStreakQueue.push_back(DmStreakResolveTask{
		.session = base::make_weak(session.get()),
		.peerId = user->id,
		.selfUid = selfUid,
		.peerUid = peerUid,
		.key = key,
	});
	if (!gDmStreakResolverRunning && qApp) {
		gDmStreakResolverRunning = true;
		QTimer::singleShot(150, [] {
			RunNextDmStreakResolve();
		});
	}
}

std::optional<DmStreakInfo> GetDmStreak(uint64 selfUid, uint64 peerUid) {
	if (!CurrentConfig().dmStreaksEnabled
		|| selfUid == 0
		|| peerUid == 0
		|| selfUid == peerUid
		|| IsStreakExcludedPeer(peerUid)) {
		return std::nullopt;
	}
	QMutexLocker lock(&gDmStreakMutex);
	EnsureDmStreaksLoadedLocked();
	const auto it = gDmStreakRecords.find(DmStreakKey(selfUid, peerUid));
	if (it == gDmStreakRecords.end() || it->second.days.size() < 2) {
		return std::nullopt;
	}
	const auto &days = it->second.days;
	const auto today = TodayLocalEpochDay();
	const auto hasToday = days.contains(today);
	const auto hasYesterday = days.contains(today - 1);
	if (!hasToday && !hasYesterday) {
		return std::nullopt;
	}
	auto cursor = hasToday ? today : (today - 1);
	auto streak = 0;
	while (days.contains(cursor)) {
		++streak;
		--cursor;
	}
	if (streak < 2) {
		return std::nullopt;
	}
	return DmStreakInfo{
		.days = streak,
		.activeToday = hasToday,
	};
}

QString FormatDmStreakBadge(uint64 selfUid, uint64 peerUid) {
	const auto info = GetDmStreak(selfUid, peerUid);
	if (!info) {
		return QString();
	}
	const auto prefix = info->activeToday
		? QString::fromUtf8("\xF0\x9F\x94\xA5")
		: QString::fromUtf8("\xE2\x8F\xB3");
	return prefix + QString::number(info->days);
}

// ============================================================================
// Per-Chat Passcode Lock (Salted SHA-256, PIN 4 / PIN 6 / Password)
// ============================================================================
namespace {

QMutex gChatLockMutex;
std::unordered_map<uint64, qint64> gUnlockedAtMs;
QElapsedTimer gChatLockClock;

qint64 ChatLockNowMs() {
	if (!gChatLockClock.isValid()) {
		gChatLockClock.start();
	}
	return gChatLockClock.elapsed();
}

QString ChatLockHashSecret(const QString &salt, const QString &secret) {
	const auto input = (salt + u":"_q + secret).toUtf8();
	return QString::fromLatin1(
		QCryptographicHash::hash(input, QCryptographicHash::Sha256).toHex().toLower());
}

bool ConstantTimeEqual(const QByteArray &a, const QByteArray &b) {
	if (a.size() != b.size() || a.isEmpty()) {
		return false;
	}
	unsigned char diff = 0;
	for (int i = 0; i < a.size(); ++i) {
		diff |= static_cast<unsigned char>(a[i] ^ b[i]);
	}
	return diff == 0;
}

bool ChatLockVerifySecret(const QString &secret) {
	const auto &cfg = CurrentConfig();
	if (cfg.chatLockPinHash.isEmpty() || cfg.chatLockPinSalt.isEmpty()) {
		return false;
	}
	const auto actual = ChatLockHashSecret(cfg.chatLockPinSalt, secret);
	return ConstantTimeEqual(actual.toUtf8(), cfg.chatLockPinHash.toUtf8());
}

void ChatLockStoreSecret(int lockType, const QString &secret) {
	auto &cfg = CurrentConfig();
	auto saltBytes = std::array<uint8_t, 16>();
	base::RandomFill(saltBytes.data(), saltBytes.size());
	const auto salt = QString::fromLatin1(
		QByteArray(reinterpret_cast<const char*>(saltBytes.data()), int(saltBytes.size())).toHex().toLower());
	cfg.chatLockType = std::clamp(lockType, 0, 2);
	cfg.chatLockPinSalt = salt;
	cfg.chatLockPinHash = ChatLockHashSecret(salt, secret);
	SaveConfig();
}

void RepaintAllWindowsForChatLock() {
	for (const auto w : QApplication::topLevelWidgets()) {
		if (w) {
			w->update();
		}
	}
}

Ui::PasswordInput *AddPasswordRow(
		not_null<Ui::GenericBox*> box,
		const QString &placeholder) {
	const auto wrap = box->addRow(
		object_ptr<Ui::RpWidget>(box),
		st::boxRowPadding);
	const auto field = Ui::CreateChild<Ui::PasswordInput>(
		wrap,
		st::defaultInputField,
		rpl::single(placeholder));
	const auto h = std::max(field->height(), st::defaultInputField.heightMin);
	wrap->resize(wrap->width(), h);
	field->setGeometry(0, 0, wrap->width(), h);
	wrap->widthValue() | rpl::on_next([=](int w) {
		field->setGeometry(0, 0, w, h);
	}, wrap->lifetime());
	return field;
}

void ShowChatLockCreateInputBox(
		not_null<Window::SessionController*> controller,
		int lockType,
		Fn<void()> onSuccess) {
	const auto isPin = (lockType == 0 || lockType == 1);
	const auto requiredLen = (lockType == 0) ? 4 : (lockType == 1 ? 6 : 4);
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);
		box->setTitle(rpl::single(I18n(isPin ? u"create_passcode"_q : u"create_password"_q)));

		const auto first = AddPasswordRow(
			box,
			I18n(isPin ? u"enter_passcode"_q : u"enter_password"_q));
		const auto repeat = AddPasswordRow(
			box,
			I18n(u"repeat_passcode"_q));
		const auto errLabel = box->addRow(
			object_ptr<Ui::FlatLabel>(box, rpl::single(QString()), st::boxLabel),
			st::boxRowPadding);
		errLabel->setTextColorOverride(st::boxTextFgError->c);

		const auto submitting = std::make_shared<bool>(false);
		const auto submit = [=] {
			if (*submitting) {
				return;
			}
			const auto s1 = first->getLastText();
			const auto s2 = repeat->getLastText();
			if (isPin) {
				bool allDigits = (s1.size() == requiredLen);
				for (const auto ch : s1) {
					if (!ch.isDigit()) {
						allDigits = false;
						break;
					}
				}
				if (!allDigits) {
					errLabel->setText(I18n(lockType == 0 ? u"type_pin4"_q : u"type_pin6"_q));
					first->showError();
					return;
				}
			} else if (s1.size() < 4) {
				errLabel->setText(Tr(u"Минимум 4 символа"_q, u"At least 4 characters"_q));
				first->showError();
				return;
			}
			if (s1 != s2) {
				errLabel->setText(I18n(u"mismatch_passcode"_q));
				repeat->showError();
				QTimer::singleShot(0, repeat, [=] {
					repeat->setText(QString());
					repeat->setFocusFast();
				});
				return;
			}
			*submitting = true;
			ChatLockStoreSecret(lockType, s1);
			const auto weakCtrl = base::make_weak(controller);
			QTimer::singleShot(0, box, [=] {
				box->closeBox();
				if (onSuccess) {
					crl::on_main(weakCtrl, [onSuccess] {
						onSuccess();
					});
				}
			});
		};

		QObject::connect(first, &Ui::PasswordInput::submitted, [=] {
			repeat->setFocusFast();
		});
		QObject::connect(repeat, &Ui::PasswordInput::submitted, submit);
		box->setFocusCallback([=] { first->setFocusFast(); });
		box->addButton(rpl::single(I18n(u"save"_q)), submit);
		box->addButton(rpl::single(I18n(u"cancel"_q)), [=] { box->closeBox(); });
	}));
}

void OpenChatLockSettingsContent(not_null<Window::SessionController*> controller) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);
		box->setTitle(rpl::single(I18n(u"chat_lock_title"_q)));

		const auto &cfg = CurrentConfig();
		const auto hasPin = ChatLockHasPin();
		const auto typeName = (cfg.chatLockType == 0)
			? I18n(u"type_pin4"_q)
			: (cfg.chatLockType == 1 ? I18n(u"type_pin6"_q) : I18n(u"type_password"_q));
		const auto statusText = hasPin
			? Tr(
				u"Активно • %1 • Заблокировано чатов: %2"_q,
				u"Active • %1 • Locked chats: %2"_q).arg(typeName).arg(ChatLockLockedCount())
			: Tr(
				u"Код-пароль не задан. Нажмите правую кнопку мыши на любой чат → «Заблокировать чат» или задайте код ниже."_q,
				u"No passcode set. Right-click any chat → \"Lock chat\" or set a passcode below."_q);
		box->addRow(
			object_ptr<Ui::FlatLabel>(box, rpl::single(statusText), st::boxLabel),
			st::boxRowPadding + style::margins(0, 0, 0, st::boxLittleSkip));

		const auto setBtn = box->addRow(
			object_ptr<Ui::SettingsButton>(
				box,
				rpl::single(I18n(hasPin ? u"change_passcode"_q : u"set_passcode"_q)),
				st::settingsButtonNoIcon),
			QMargins(0, 0, 0, 0));
		setBtn->setClickedCallback([=] {
			box->closeBox();
			ShowChatLockSetPinBox(controller, [=] {
				OpenChatLockSettingsContent(controller);
			});
		});

		if (hasPin) {
			const auto autoLockBtn = box->addRow(
				object_ptr<Ui::SettingsButton>(
					box,
					rpl::single(I18n(u"autolock_title"_q) + u": "_q + ChatLockAutoLockLabel(CurrentConfig().chatLockAutoLockMs)),
					st::settingsButtonNoIcon),
				QMargins(0, 0, 0, 0));
			autoLockBtn->setClickedCallback([=] {
				static constexpr int64 kVals[] = { -1, 0, 60000, 300000, 900000, 3600000 };
				controller->show(Box([=](not_null<Ui::GenericBox*> picker) {
					picker->setTitle(rpl::single(I18n(u"autolock_title"_q)));
					for (const auto ms : kVals) {
						const auto selected = (CurrentConfig().chatLockAutoLockMs == ms);
						const auto label = (selected ? u"✓ "_q : u"   "_q) + ChatLockAutoLockLabel(ms);
						const auto b = picker->addRow(
							object_ptr<Ui::SettingsButton>(picker, rpl::single(label), st::settingsButtonNoIcon),
							QMargins(0, 0, 0, 0));
						b->setClickedCallback([=] {
							CurrentConfig().chatLockAutoLockMs = ms;
							SaveConfig();
							picker->closeBox();
							box->closeBox();
							OpenChatLockSettingsContent(controller);
						});
					}
					picker->addButton(rpl::single(I18n(u"cancel"_q)), [=] { picker->closeBox(); });
				}));
			});

			const auto bgToggle = box->addRow(
				object_ptr<Ui::SettingsButton>(
					box,
					rpl::single(I18n(u"lock_on_bg"_q)),
					st::settingsButtonNoIcon),
				QMargins(0, 0, 0, 0));
			bgToggle->toggleOn(rpl::single(CurrentConfig().chatLockOnBackground));
			bgToggle->toggledValue() | rpl::skip(1) | rpl::on_next([](bool v) {
				CurrentConfig().chatLockOnBackground = v;
				SaveConfig();
			}, bgToggle->lifetime());

			const auto lockNowBtn = box->addRow(
				object_ptr<Ui::SettingsButton>(
					box,
					rpl::single(I18n(u"lock_all_now"_q)),
					st::settingsButtonNoIcon),
				QMargins(0, 0, 0, 0));
			lockNowBtn->setClickedCallback([=] {
				ChatLockClearUnlocks();
				RepaintAllWindowsForChatLock();
				controller->showToast(Tr(u"Все защищённые чаты заблокированы"_q, u"All locked chats re-locked"_q));
			});

			if (!CurrentConfig().lockedChatIds.empty()) {
				box->addRow(
					object_ptr<Ui::FlatLabel>(
						box,
						rpl::single(Tr(u"Заблокированные чаты (клик — снять):"_q, u"Locked chats (click to remove):"_q)),
						st::boxLabel),
					st::boxRowPadding + style::margins(0, st::boxLittleSkip, 0, 0));
				auto &data = controller->session().data();
				for (const auto rawId : CurrentConfig().lockedChatIds) {
					const auto peer = data.peerLoaded(PeerId(rawId));
					const auto title = peer
						? (u"🔒 "_q + peer->name())
						: u"🔒 Chat #%1"_q.arg(rawId);
					const auto row = box->addRow(
						object_ptr<Ui::SettingsButton>(box, rpl::single(title), st::settingsButtonNoIcon),
						QMargins(0, 0, 0, 0));
					row->setClickedCallback([=] {
						CurrentConfig().lockedChatIds.erase(rawId);
						{
							QMutexLocker lock(&gChatLockMutex);
							gUnlockedAtMs.erase(rawId);
						}
						SaveConfig();
						RepaintAllWindowsForChatLock();
						box->closeBox();
						OpenChatLockSettingsContent(controller);
					});
				}
			}

			const auto disableBtn = box->addRow(
				object_ptr<Ui::SettingsButton>(
					box,
					rpl::single(I18n(u"disable_lock"_q)),
					st::settingsButtonNoIcon),
				style::margins(0, st::boxLittleSkip, 0, 0));
			disableBtn->setClickedCallback([=] {
				auto &c = CurrentConfig();
				c.lockedChatIds.clear();
				c.chatLockPinHash.clear();
				c.chatLockPinSalt.clear();
				c.chatLockType = 0;
				ChatLockClearUnlocks();
				SaveConfig();
				RepaintAllWindowsForChatLock();
				box->closeBox();
				controller->showToast(Tr(u"Блокировка чатов отключена"_q, u"Chat lock disabled"_q));
			});
		}

		box->addButton(rpl::single(I18n(u"close"_q)), [=] { box->closeBox(); });
	}));
}

} // namespace

bool ChatLockHasPin() {
	const auto &cfg = CurrentConfig();
	return !cfg.chatLockPinHash.isEmpty() && !cfg.chatLockPinSalt.isEmpty();
}

bool ChatLockIsLocked(uint64 peerId) {
	if (peerId == 0 || !ChatLockHasPin()) {
		return false;
	}
	return CurrentConfig().lockedChatIds.count(peerId) > 0;
}

bool ChatLockNeedsUnlock(uint64 peerId) {
	if (!ChatLockIsLocked(peerId)) {
		return false;
	}
	QMutexLocker lock(&gChatLockMutex);
	const auto it = gUnlockedAtMs.find(peerId);
	if (it == gUnlockedAtMs.end()) {
		return true;
	}
	const auto timeout = CurrentConfig().chatLockAutoLockMs;
	if (timeout > 0 && (ChatLockNowMs() - it->second) >= timeout) {
		gUnlockedAtMs.erase(it);
		return true;
	}
	return false;
}

void ChatLockMarkUnlocked(uint64 peerId) {
	if (peerId == 0) {
		return;
	}
	QMutexLocker lock(&gChatLockMutex);
	gUnlockedAtMs[peerId] = ChatLockNowMs();
}

void ChatLockOnChatExit(uint64 peerId) {
	if (peerId == 0 || !ChatLockIsLocked(peerId)) {
		return;
	}
	QMutexLocker lock(&gChatLockMutex);
	const auto timeout = CurrentConfig().chatLockAutoLockMs;
	if (timeout == 0) {
		gUnlockedAtMs.erase(peerId);
	} else if (gUnlockedAtMs.find(peerId) != gUnlockedAtMs.end()) {
		gUnlockedAtMs[peerId] = ChatLockNowMs();
	}
}

void ChatLockOnAppBackground() {
	if (!CurrentConfig().chatLockOnBackground || !ChatLockHasPin()) {
		return;
	}
	ChatLockClearUnlocks();
	RepaintAllWindowsForChatLock();
}

void ChatLockClearUnlocks() {
	QMutexLocker lock(&gChatLockMutex);
	gUnlockedAtMs.clear();
}

int ChatLockLockedCount() {
	return ChatLockHasPin() ? int(CurrentConfig().lockedChatIds.size()) : 0;
}

QString ChatLockAutoLockLabel(int64 ms) {
	if (ms < 0) return I18n(u"pg_off"_q);
	if (ms == 0) return I18n(u"autolock_immediate"_q);
	if (ms == 60000) return I18n(u"autolock_1m"_q);
	if (ms == 300000) return I18n(u"autolock_5m"_q);
	if (ms == 900000) return I18n(u"autolock_15m"_q);
	return I18n(u"autolock_1h"_q);
}

void ShowChatLockSetPinBox(
		not_null<Window::SessionController*> controller,
		Fn<void()> onSuccess) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(I18n(u"choose_lock_type"_q)));
		const std::pair<QString, int> opts[] = {
			{ I18n(u"type_pin4"_q), 0 },
			{ I18n(u"type_pin6"_q), 1 },
			{ I18n(u"type_password"_q), 2 },
		};
		for (const auto &[label, type] : opts) {
			const auto b = box->addRow(
				object_ptr<Ui::SettingsButton>(box, rpl::single(label), st::settingsButtonNoIcon),
				QMargins(0, 0, 0, 0));
			b->setClickedCallback([=] {
				box->closeBox();
				ShowChatLockCreateInputBox(controller, type, onSuccess);
			});
		}
		box->addButton(rpl::single(I18n(u"cancel"_q)), [=] { box->closeBox(); });
	}));
}

void ShowChatLockVerifyBox(
		not_null<Window::SessionController*> controller,
		const QString &title,
		Fn<void()> onSuccess) {
	if (!ChatLockHasPin()) {
		if (onSuccess) onSuccess();
		return;
	}
	const auto lockType = CurrentConfig().chatLockType;
	const auto isPin = (lockType == 0 || lockType == 1);
	const auto autoSubmitLen = (lockType == 0) ? 4 : (lockType == 1 ? 6 : 0);
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);
		box->setTitle(rpl::single(title.isEmpty() ? I18n(u"unlock_chat"_q) : title));

		const auto input = AddPasswordRow(
			box,
			I18n(isPin ? u"enter_passcode"_q : u"enter_password"_q));
		const auto errLabel = box->addRow(
			object_ptr<Ui::FlatLabel>(box, rpl::single(QString()), st::boxLabel),
			st::boxRowPadding);
		errLabel->setTextColorOverride(st::boxTextFgError->c);

		const auto checking = std::make_shared<bool>(false);
		const auto check = [=] {
			if (*checking) {
				return;
			}
			const auto entered = input->getLastText();
			if (entered.isEmpty()) {
				return;
			}
			if (ChatLockVerifySecret(entered)) {
				*checking = true;
				const auto weakCtrl = base::make_weak(controller);
				QTimer::singleShot(0, box, [=] {
					box->closeBox();
					if (onSuccess) {
						crl::on_main(weakCtrl, [onSuccess] {
							onSuccess();
						});
					}
				});
			} else {
				*checking = true;
				errLabel->setText(I18n(u"wrong_passcode"_q));
				input->showError();
				QTimer::singleShot(0, input, [=] {
					input->setText(QString());
					input->setFocusFast();
					*checking = false;
				});
			}
		};

		QObject::connect(input, &Ui::PasswordInput::submitted, [=] {
			QTimer::singleShot(0, box, check);
		});
		if (autoSubmitLen > 0) {
			QObject::connect(input, &Ui::PasswordInput::changed, [=] {
				if (!*checking && input->getLastText().size() >= autoSubmitLen) {
					QTimer::singleShot(0, box, check);
				}
			});
		}
		box->setFocusCallback([=] { input->setFocusFast(); });
		box->addButton(rpl::single(I18n(u"confirm"_q)), check);
		box->addButton(rpl::single(I18n(u"cancel"_q)), [=] { box->closeBox(); });
	}));
}

void ToggleChatLockForPeer(
		not_null<Window::SessionController*> controller,
		uint64 peerId,
		const QString &peerName) {
	if (peerId == 0) {
		return;
	}
	const auto applyToggle = [=] {
		auto &locked = CurrentConfig().lockedChatIds;
		const auto wasLocked = locked.count(peerId) > 0;
		if (wasLocked) {
			locked.erase(peerId);
			{
				QMutexLocker lock(&gChatLockMutex);
				gUnlockedAtMs.erase(peerId);
			}
			SaveConfig();
			RepaintAllWindowsForChatLock();
			controller->showToast(Tr(u"Блокировка снята: "_q, u"Unlocked: "_q) + peerName);
		} else {
			locked.insert(peerId);
			ChatLockMarkUnlocked(peerId);
			SaveConfig();
			RepaintAllWindowsForChatLock();
			controller->showToast(Tr(u"Чат заблокирован: "_q, u"Chat locked: "_q) + peerName);
		}
	};
	if (!ChatLockHasPin()) {
		ShowChatLockSetPinBox(controller, applyToggle);
		return;
	}
	if (ChatLockIsLocked(peerId)) {
		ShowChatLockVerifyBox(
			controller,
			I18n(u"unlock_chat_action"_q),
			applyToggle);
	} else {
		applyToggle();
	}
}

void ShowChatLockSettingsBox(not_null<Window::SessionController*> controller) {
	if (ChatLockHasPin()) {
		ShowChatLockVerifyBox(
			controller,
			I18n(u"chat_lock_title"_q),
			[=] { OpenChatLockSettingsContent(controller); });
	} else {
		OpenChatLockSettingsContent(controller);
	}
}

} // namespace PixelGram
