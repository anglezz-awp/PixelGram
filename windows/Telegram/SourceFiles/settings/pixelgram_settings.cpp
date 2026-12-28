/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "settings/pixelgram_settings.h"
#include "base/random.h"
#include "apiwrap.h"
#include "core/application.h"
#include "core/core_settings.h"
#include "data/data_session.h"
#include "data/data_user.h"
#include "data/data_chat_filters.h"
#include "storage/localimageloader.h"
#include "core/application.h"
#include "core/launcher.h"
#include <QtCore/QCryptographicHash>
#include <QtCore/QProcess>
#include <QtCore/QStorageInfo>
#include <QtCore/QUrl>
#include <QtNetwork/QNetworkAccessManager>
#include <QtNetwork/QNetworkReply>
#include <QtNetwork/QNetworkRequest>
#include <QtWidgets/QApplication>
#include "main/main_account.h"
#include "main/main_domain.h"
#include "main/main_session.h"
#include "ui/pixelgram_avatar_shapes.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/style/style_core_font.h"

#include "ui/boxes/confirm_box.h"
#include "ui/layers/generic_box.h"
#include "ui/widgets/checkbox.h"
#include "ui/widgets/labels.h"
#include "ui/widgets/discrete_sliders.h"
#include "ui/wrap/vertical_layout.h"
#include "ui/painter.h"
#include "ui/rect.h"
#include "window/window_session_controller.h"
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

#include <QtCore/QDateTime>
#include <QtCore/QFile>
#include <QtCore/QSaveFile>
#include <QtCore/QTimer>
#include <QtCore/QRegularExpression>
#include <QtCore/QJsonDocument>
#include <QtCore/QJsonArray>
#include <QtCore/QJsonObject>
#include <QtNetwork/QHostAddress>
#include <QtGui/QPainterPath>
#include <QtGui/QLinearGradient>
#include <QtGui/QMouseEvent>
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
		Painter p(this);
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
		Painter p(this);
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
		Painter p(this);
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
		Painter p(this);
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

void SaveConfig() {
	QJsonObject root;
	const auto &cfg = CurrentConfig();
	Ui::Text::SetAutoRevealSpoilers(cfg.autoRevealSpoilers);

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
	root["autoCheckUpdates"] = cfg.autoCheckUpdates;
	root["ignoredUpdateTag"] = cfg.ignoredUpdateTag;
	root["snoozedUpdateTag"] = cfg.snoozedUpdateTag;
	root["snoozeUpdateLaunches"] = cfg.snoozeUpdateLaunches;

	root["wsProxyEnabled"] = cfg.wsProxyEnabled;
	root["wsProxyPort"] = cfg.wsProxyPort;
	root["wsProxySecret"] = cfg.wsProxySecret;
	root["wsProxyDisableTls"] = cfg.wsProxyDisableTls;
	root["wsProxyCustomDomain"] = cfg.wsProxyCustomDomain;
	root["wsProxyConnectTimeoutMs"] = cfg.wsProxyConnectTimeoutMs;

	QSaveFile file(ConfigFilePath());
	if (file.open(QIODevice::WriteOnly)) {
		const auto data = QJsonDocument(root).toJson(QJsonDocument::Indented);
		if (file.write(data) == data.size()) {
			file.commit();
		}
	}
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
	if (root.contains("autoCheckUpdates")) cfg.autoCheckUpdates = root["autoCheckUpdates"].toBool();
	if (root.contains("ignoredUpdateTag")) cfg.ignoredUpdateTag = root["ignoredUpdateTag"].toString();
	if (root.contains("snoozedUpdateTag")) cfg.snoozedUpdateTag = root["snoozedUpdateTag"].toString();
	if (root.contains("snoozeUpdateLaunches")) {
		cfg.snoozeUpdateLaunches = std::clamp(root["snoozeUpdateLaunches"].toInt(0), 0, 100);
	}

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
		box->setWidth(400);
		box->setTitle(rpl::single(QString::fromUtf8("Предупреждение")));
		box->addRow(object_ptr<Ui::FlatLabel>(
			box,
			rpl::single(QString::fromUtf8(
				"Внимание: Невидимка для историй сейчас выключена!\n\n"
				"Автор увидит ваш просмотр. Включить невидимку перед открытием?")),
			st::boxLabel),
			st::boxRowPadding);

		box->addButton(rpl::single(QString::fromUtf8("Включить невидимку")), [=] {
			CurrentConfig().dontReadStories = true;
			SaveConfig();
			box->closeBox();
			callback();
		});

		box->addButton(rpl::single(QString::fromUtf8("Открыть без предупреждений")), [=] {
			CurrentConfig().storyGhostAlert = false;
			SaveConfig();
			box->closeBox();
			callback();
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
		return QString::fromUtf8(file.readAll());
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
		changes.append(u"Отключение TLS для WS-Proxy"_q);
	}
	if (root.contains("wsProxyCustomDomain")) {
		const auto dom = root["wsProxyCustomDomain"].toString().trimmed().toLower();
		if (dom != cfg.wsProxyCustomDomain) {
			changes.append(u"Свой домен WS-Proxy"_q);
		}
	}
	if (root.contains("wsProxyPort")) {
		const auto p = root["wsProxyPort"].toInt();
		const auto norm = (p == 443 || p <= 0 || p > 65535) ? 1443 : p;
		if (norm != cfg.wsProxyPort) {
			changes.append(u"Порт WS-Proxy"_q);
		}
	}
	if (root.contains("linkGuardCheckEnabled")
		&& root["linkGuardCheckEnabled"].toBool() != cfg.linkGuardCheckEnabled) {
		changes.append(u"Проверка ссылок Link Guard"_q);
	}
	if (root.contains("linkGuardWhitelist")) {
		std::vector<QString> nextWl;
		for (const auto &v : root["linkGuardWhitelist"].toArray()) {
			if (int(nextWl.size()) >= kMaxWhitelistEntries) break;
			const auto d = v.toString().trimmed().toLower();
			if (!d.isEmpty() && d.size() <= 253) nextWl.push_back(d);
		}
		if (nextWl != cfg.linkGuardWhitelist) {
			changes.append(u"Исключения Link Guard (whitelist)"_q);
		}
	}
	if (root.contains("bypassProtection")
		&& root["bypassProtection"].toBool() != cfg.bypassProtection) {
		changes.append(u"Обход запрета копирования"_q);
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
	const auto limitLabel = realPremium ? u"4 ГБ"_q : u"2 ГБ"_q;
	const auto partGb = realPremium ? u"3.81 ГБ"_q : u"1.90 ГБ"_q;
	const auto lastSuffix = QString::fromLatin1(".%1").arg(partsCount, 3, 10, QLatin1Char('0'));
	const auto text = u"Файл «%1» (%2 ГБ) превышает реальный лимит Telegram (%3).\n\n"
		"Нарезать его локально на %4 ч. (.001 … %5, до %6 каждая) и отправить?\n\n"
		"Собрать обратно можно в 7-Zip, WinRAR или командой copy /b."_q
		.arg(fileName, sizeGb, limitLabel, QString::number(partsCount), lastSuffix, partGb);

	const auto weak = base::make_weak(controller);
	controller->show(Ui::MakeConfirmBox({
		.text = rpl::single(text),
		.confirmed = [=, onSplitReady = std::move(onSplitReady)](Fn<void()> close) mutable {
			close();
			if (const auto strong = weak.get()) {
				strong->showToast(u"Нарезаю «%1» на %2 ч...."_q.arg(fileName).arg(partsCount));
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
							strong->showToast(u"Недостаточно места на диске (Temp) для нарезки файла"_q);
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
							strong->showToast(u"Не удалось открыть файл для нарезки"_q);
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
							strong->showToast(u"Ошибка при нарезке файла"_q);
						}
					});
					return;
				}

				crl::on_main(weak, [weak, partPaths = std::move(partPaths), onSplitReady = std::move(onSplitReady)]() mutable {
					if (const auto strong = weak.get()) {
						strong->showToast(u"Файл нарезан на %1 ч."_q.arg(partPaths.size()));
						onSplitReady(std::move(partPaths));
					}
				});
			});
		},
		.confirmText = rpl::single(u"Нарезать и отправить"_q),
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
	const auto appDir = QCoreApplication::applicationDirPath();
	return QFile::exists(appDir + u"/unins000.exe"_q);
}

QString FormatBytesShort(int64 bytes) {
	if (bytes <= 0) {
		return QString();
	}
	return QString::number(double(bytes) / (1024.0 * 1024.0), 'f', 1) + u" МБ"_q;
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
		controller->showToast(u"Загрузка обновления уже идёт"_q);
		return;
	}
	const auto assetUrl = QUrl(info.assetUrl);
	if (!IsTrustedGitHubUrl(assetUrl)) {
		controller->showToast(u"Недоверенный URL обновления"_q);
		return;
	}
	gUpdateDownloadInFlight = true;

	const auto weak = base::make_weak(controller);
	const auto statusVar = std::make_shared<rpl::variable<QString>>(
		u"Подготовка к загрузке PixelGram %1…"_q.arg(info.version));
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
		box->setTitle(rpl::single(u"Обновление PixelGram %1"_q.arg(info.version)));
		box->setWidth(st::boxWidth);
		box->addRow(
			object_ptr<Ui::FlatLabel>(
				box,
				statusVar->value(),
				st::boxLabel));
		box->addButton(rpl::single(u"Отмена"_q), [=] {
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
		*statusVar = u"Проверка контрольной суммы SHA-256…"_q;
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
						strong->showToast(u"Ошибка проверки SHA-256! Загрузка отменена."_q);
					}
					finishCleanup();
					return;
				}

				*statusVar = u"Запуск установки и перезапуск…"_q;
				bool launched = false;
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

				if (const auto b = boxWeak->data()) {
					b->closeBox();
				}
				finishCleanup();
				if (launched) {
					Core::Quit();
				} else if (const auto strong = weak.get()) {
					strong->showToast(u"Не удалось запустить установщик обновления"_q);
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
				strong->showToast(u"Не удалось создать временный файл обновления"_q);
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
				*statusVar = u"Скачивание %1% (%2 / %3)"_q
					.arg(pct)
					.arg(FormatBytesShort(received), FormatBytesShort(effectiveTotal));
			} else {
				*statusVar = u"Скачивание (%1)…"_q.arg(FormatBytesShort(received));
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
					strong->showToast(u"Ошибка загрузки обновления"_q);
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
				strong->showToast(u"Не удалось проверить обновления (проверь соединение)"_q);
			}
			return;
		}
		const auto doc = QJsonDocument::fromJson(body);
		if (!doc.isObject()) {
			if (interactive) {
				strong->showToast(u"Ошибка чтения данных релиза"_q);
			}
			return;
		}
		const auto obj = doc.object();
		const auto tagName = obj["tag_name"].toString();
		const auto remoteVer = NormalizeVersionTag(tagName);
		if (remoteVer.isEmpty()) {
			return;
		}

		const auto preferSetup = IsInstalledViaSetup();
		const auto wantName = preferSetup
			? u"PixelGram-Windows-x64-setup.exe"_q
			: u"PixelGram-Windows-x64-portable.zip"_q;
		const auto fallbackName = preferSetup
			? u"PixelGram-Windows-x64-portable.zip"_q
			: u"PixelGram-Windows-x64-setup.exe"_q;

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
				found.isPortable = name.endsWith(u".zip"_q, Qt::CaseInsensitive);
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
			found.isPortable = fallbackName.endsWith(u".zip"_q, Qt::CaseInsensitive);
		}

		if (CompareVersions(CurrentDesktopVersion(), remoteVer) >= 0 || found.assetUrl.isEmpty()) {
			gAvailableUpdate.reset();
			if (interactive && showUpToDateToast) {
				strong->showToast(u"Установлена последняя версия PixelGram %1"_q.arg(CurrentDesktopVersion()));
			}
			return;
		}

		gAvailableUpdate = found;

		if (!interactive) {
			auto &cfg = CurrentConfig();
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

		ShowUpdateDialog(strong, found);
	});
}

} // namespace

QString CurrentDesktopVersion() {
	return u"13.5.13"_q;
}

std::optional<UpdateInfo> AvailableUpdate() {
	return gAvailableUpdate;
}

void CheckForUpdatesOnLaunch(not_null<Window::SessionController*> controller) {
	if (gLaunchCheckScheduled || !CurrentConfig().autoCheckUpdates) {
		return;
	}
	gLaunchCheckScheduled = true;
	const auto weak = base::make_weak(controller);
	QTimer::singleShot(4500, [weak] {
		if (const auto strong = weak.get()) {
			FetchLatestRelease(strong, false, false);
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
	controller->showToast(u"Проверка обновлений PixelGram…"_q);
	FetchLatestRelease(controller, true, showUpToDateToast);
}

void ShowUpdateDialog(
		not_null<Window::SessionController*> controller,
		const UpdateInfo &info) {
	const auto modeLabel = info.isPortable ? u"Portable ZIP"_q : u"Установщик Setup"_q;
	const auto sizeStr = FormatBytesShort(info.assetSize);
	const auto text = u"Доступна новая версия PixelGram %1 (установлена %2).\n\n"
		"Пакет: %3%4\n"
		"Контрольная сумма SHA-256 будет проверена автоматически перед установкой."_q
		.arg(
			info.version,
			CurrentDesktopVersion(),
			modeLabel,
			sizeStr.isEmpty() ? QString() : (u" • "_q + sizeStr));

	const auto weak = base::make_weak(controller);
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(u"Обновление PixelGram %1"_q.arg(info.version)));
		box->setWidth(st::boxWidth);
		box->addRow(
			object_ptr<Ui::FlatLabel>(
				box,
				rpl::single(text),
				st::boxLabel));
		box->addButton(rpl::single(u"Обновить"_q), [=] {
			box->closeBox();
			if (const auto strong = weak.get()) {
				StartUpdateDownloadAndInstall(strong, info);
			}
		});
		box->addButton(rpl::single(u"Не сейчас"_q), [=] {
			auto &cfg = CurrentConfig();
			cfg.snoozedUpdateTag = info.tagName;
			cfg.snoozeUpdateLaunches = 10;
			SaveConfig();
			box->closeBox();
		});
		box->addLeftButton(rpl::single(u"Пропустить"_q), [=] {
			auto &cfg = CurrentConfig();
			cfg.ignoredUpdateTag = info.tagName;
			SaveConfig();
			box->closeBox();
		});
	}));
}

} // namespace PixelGram
