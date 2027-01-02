#pragma once

#include <QtCore/QString>
#include <QtCore/QStringView>
#include <QtGui/QColor>
#include <QtGui/QImage>
#include <QtCore/QRect>
#include <QtCore/QRectF>
#include <base/basic_types.h>
#include <rpl/producer.h>
#include <optional>
#include <set>

class QPainter;
class UserData;
class HistoryItem;

namespace Window {
class SessionController;
} // namespace Window

namespace Main {
class Session;
} // namespace Main

namespace PixelGram {

enum class AvatarShape : int {
	Custom = 0,    // Base rounded rect (with corner radius slider)
	Circle = 1,    // Perfect circle
	Squircle = 2,  // Superellipse
	Cookie = 3,    // 8-petal scalloped cookie (M3 Expressive)
	Sunflower = 4, // 12-petal flower (M3)
	Clover = 5,    // 4-leaf clover (M3)
	Hexagon = 6,   // Rounded hexagon (M3 Puffy)
};

enum class ContextMenuDisplay : int {
	Shown = 0,
	Extended = 1,
	Hidden = 2,
};

enum class ChannelBottomAction : int {
	Discuss = 0,
	Mute = 1,
	Hide = 2,
};

enum class AntiDeleteMark : int {
	Text = 0,
	Emoji = 1,
	Hidden = 2,
	Custom = 3,
};

enum class M3Variant : int {
	TonalSpot = 0,
	Expressive = 1,
	FruitSalad = 2,
	Vibrant = 3,
	Neutral = 4,
	Monochrome = 5,
	Rainbow = 6,
	Fidelity = 7,
	Content = 8,
	OLED = 9,
};

struct Config {
	// Base / Spy Mode
	bool antiDelete = true;
	AntiDeleteMark antiDeleteMark = AntiDeleteMark::Text;
	QString antiDeleteCustomMark = u"удалено"_q;
	uint32 antiDeleteMarkColor = 0; // 0 = default theme error color
	bool saveMessageRevisions = true;
	int spyAutoCleanDays = 0; // 0 = Off
	bool bypassProtection = true;
	bool blurMediaBackground = true;
	bool deletedMessagesHidden = false;

	// Ghost Mode (Block 1 & 2)
	bool ghostMode = false; // master toggle compatibility
	bool dontReadMessages = false;
	bool dontReadStories = false;
	bool dontSendOnline = false;
	bool dontSendTyping = false;
	bool hideTyping = false; // compatibility
	bool goOfflineAutomatically = false;
	bool storyGhostAlert = true;

	// Other (Block 3)
	bool localPremium = false;
	bool disableAds = true;
	int localColorIndex = -1;
	uint64 localBackgroundEmojiId = 0;
	int localProfileColorIndex = -1;
	uint64 localProfileBackgroundEmojiId = 0;
	uint64 localEmojiStatusId = 0;

	// Appearance & M3 Avatar Shapes (Block 4)
	AvatarShape avatarShape = AvatarShape::Circle;
	int avatarCornerRadius = 50; // 0..50%
	bool singleCornerRadius = false;
	bool disableCustomBackgrounds = false;
	bool hidePremiumStatuses = false;
	QString monospaceFont;
	bool hideAllChatsTab = false;
	bool trayGhostMode = true;
	bool trayStreamerMode = false;
	bool streamerModeActive = false;
	bool drawerMyProfile = true;
	bool drawerNewGroup = true;
	bool drawerNewChannel = true;
	bool drawerContacts = true;
	bool drawerCalls = true;
	bool drawerSavedMessages = true;
	bool drawerNightMode = true;
	bool drawerGhostMode = true;
	bool drawerStreamerMode = true;

	// Chats & Messages (Block 5)
	bool showOnlyAddedStickers = false;
	bool unlimitedRecentStickers = true;
	bool hideReactionsBar = false;
	bool hideReactionsUnderMessage = false;
	bool hideReactionsAnimations = false;
	ChannelBottomAction channelBottomAction = ChannelBottomAction::Discuss;
	bool quickAdminShortcuts = false;
	bool disableGreetingSticker = true;
	ContextMenuDisplay menuMessageShot = ContextMenuDisplay::Shown;
	bool replaceWithIcons = false;
	bool removeMessageTail = true;
	bool hideSideShareButton = false;
	bool disableColorfulReplies = false;
	bool translucentDeletedMessages = true;
	bool autoRevealSpoilers = false;
	bool unlimitedPinnedChats = true;
	bool dmStreaksEnabled = true;
	bool videoLoopEnabled = false;
	int messageBubbleRadius = 16;
	ContextMenuDisplay menuReactions = ContextMenuDisplay::Shown;
	ContextMenuDisplay menuViews = ContextMenuDisplay::Shown;
	ContextMenuDisplay menuHideLocally = ContextMenuDisplay::Extended;
	ContextMenuDisplay menuUserMessages = ContextMenuDisplay::Shown;
	ContextMenuDisplay menuDetails = ContextMenuDisplay::Shown;
	ContextMenuDisplay menuRepeat = ContextMenuDisplay::Shown;
	bool showAttachButton = true;
	bool showCommandsButton = true;
	bool showTtlButton = true;
	bool showEmojiButton = true;
	bool showVoiceButton = true;
	bool showGiftButton = true;
	bool uiSounds = true;
	bool dynamicVoiceMorph = true;
	bool typingAnimation = true;
	bool animTouRipples = true;
	bool smoothInertialScroll = false;
	bool animSlidingPill = true;
	bool animSpringMessages = true;
	bool animReactionBounce = true;
	bool animSoftReveal = true;
	bool animChatTransitions = true;
	bool openAttachOnHover = false;
	bool openEmojiOnHover = false;

	// Webview Tweaks
	bool spoofWebviewAsAndroid = true;
	bool increaseWebviewHeight = true;
	bool increaseWebviewWidth = true;

	// Ghost Extensions
	bool markReadAfterAction = true;

	// Profile & UI
	bool showPeerId = true;

	// Confirmations & Extras
	bool stickerConfirmation = false;
	bool voiceConfirmation = false;
	bool roundConfirmation = false;
	bool confirmCalls = false;
	bool timeWithSeconds = false;
	bool alwaysSendHdPhotos = false;
	bool showOnlineStatusInDialogs = true;
	bool hideVoiceTranscriptionInDialogs = false;
	bool collapseVoiceTranscripts = true;
	bool boostNetworkSpeed = true;

	// Customizable Window / Dialogs Header Title (0=Telegram, 1=PixelGram, 2=Name, 3=@username, 4=Custom)
	int dialogsHeaderTitleMode = 1;
	QString dialogsHeaderCustomTitle;

	// Chat 3-dot / context menu toggles
	bool chatMenuShowDeleted = true;
	bool chatMenuShowLock = true;

	// Per-chat passcode lock (kept strictly local, NEVER exported to JSON configs)
	QString chatLockPinHash;
	QString chatLockPinSalt;
	int chatLockType = 0; // 0 = PIN 4, 1 = PIN 6, 2 = Alphanumeric password
	bool chatLockOnBackground = true;
	int64 chatLockAutoLockMs = 300000; // -1=off, 0=immediate, >0=ms
	std::set<uint64> lockedChatIds;

	// Link Guard
	bool linkGuardCheckEnabled = true;
	int linkGuardShowMode = 0; // 0 = Suspicious, 1 = Always
	bool linkGuardExpandShort = true;
	bool linkGuardCheckAge = false;
	bool linkGuardCleanOnOpen = true;
	bool linkGuardCleanOutgoing = false;
	bool linkGuardAggressive = false;
	bool linkGuardUseDatabase = true;
	std::vector<QString> linkGuardWhitelist;
	int64 linkGuardStatsCleaned = 0;
	int64 linkGuardStatsWarned = 0;
	QString linkGuardDbBuilt;
	int linkGuardDbEntries = 0;
	uint64 linkGuardDbCheckedAt = 0;

	// Material 3 Seed
	uint32 m3SeedColor = 0xFF917BBD;
	int m3ColorSchemeVariant = 0;
	double m3ContrastLevel = 0.0;

	// Interface Design (master & per-component toggles)
	bool classicTelegramSettings = false;
	bool materialChatList = true;
	bool materialChats = true;
	bool materialProfile = true;
	bool materialSidebar = true;
	bool materialQrCode = true;
	bool materialPalette = true;

	// Chat Background & Snowfall (matches Android)
	int chatBgMode = 0; // 0=Default, 1=Grid, 2=Gradient, 3=Solid, 4=Dots, 5=Diagonal, 6=Waves, 7=Circles, 8=Image
	QString chatBgImagePath;
	bool snowInDialogs = false;
	bool snowInChat = false;
	int snowParticleStyle = 0; // 0=Snow, 1=Sakura, 2=Matrix, 3=Rain, 4=Autumn Leaves

	// Auto-Updater (GitHub Releases)
	bool autoCheckUpdates = true;
	QString ignoredUpdateTag;
	QString snoozedUpdateTag;
	int snoozeUpdateLaunches = 0;
	QString installedUpdateTag;
	QString installedAssetSha256;

	// PixelGram Profile Banner & Exclusive User Badge (local + Firebase sync)
	bool pixelgramBadgeEnabled = true;
	QString pixelgramBadgeStyle = u"cherry"_q; // "cherry" | "accent" | "mono" | "donor" | "dev"
	QString profileBannerType = u"none"_q; // "none" | "solid" | "pattern" | "image" | "gif" | "mp4"
	uint32 profileBannerColor = 0xFF98264E;
	uint32 profileBannerColor2 = 0xFF3E0019;
	QString profileBannerPattern = u"grid"_q; // base + donor_* + dev_* patterns
	QString profileBannerLocalPath;
	int64 profileBannerUpdatedAt = 0;
	QString firebaseRefreshToken;
	QString firebaseUid;

	// WS-Proxy (Local MTProto -> WebSocket Proxy)
	bool wsProxyEnabled = true;
	int wsProxyPort = 1443;
	QString wsProxySecret;
	bool wsProxyDisableTls = false;
	QString wsProxyCustomDomain;
	int wsProxyConnectTimeoutMs = 6000;

	// Auto-Reply (Автоответчик)
	struct AutoReplyRule {
		QString id;
		bool enabled = true;
		QString name;
		QString replyText;
		bool scheduleEnabled = false;
		int startMinute = 23 * 60; // 23:00
		int endMinute = 8 * 60;    // 08:00
		int daysMask = 127;        // bit 0 = Mon .. bit 6 = Sun
		int userMode = 0;          // 0 = all private, 1 = only listed, 2 = except listed
		QString users;             // comma/newline separated @username or user ID
		int matchMode = 0;         // 0 = any, 1 = contains keywords, 2 = exact match
		QString keywords;          // comma/newline separated keywords
	};
	bool autoReplyEnabled = false;
	int autoReplyCooldownMinutes = 10;
	int autoReplyDelaySeconds = 2;
	bool autoReplyIgnoreBots = true;
	bool autoReplyIgnoreMuted = false;
	bool autoReplyQuoteMessage = true;
	std::vector<AutoReplyRule> autoReplyRules;

	[[nodiscard]] int activeGhostCount() const {
		return (dontReadMessages ? 1 : 0)
			+ (dontReadStories ? 1 : 0)
			+ (dontSendOnline ? 1 : 0)
			+ (dontSendTyping ? 1 : 0)
			+ (goOfflineAutomatically ? 1 : 0);
	}

	void setMasterGhostMode(bool enabled) {
		dontReadMessages = enabled;
		dontReadStories = enabled;
		dontSendOnline = enabled;
		dontSendTyping = enabled;
		goOfflineAutomatically = enabled;
		ghostMode = enabled;
		hideTyping = enabled;
	}
};

[[nodiscard]] Config &CurrentConfig();
inline Config &ModifyConfig() { return CurrentConfig(); }
void SaveConfig();
void LoadConfig();
[[nodiscard]] bool IsRussian();
[[nodiscard]] QString ActiveLangCode();
[[nodiscard]] QString I18n(QStringView key);
[[nodiscard]] QString Tr(QStringView ru, QStringView en);
[[nodiscard]] QString GenerateRandomSecret();
[[nodiscard]] bool IsValidHexSecret(const QString &secret);
[[nodiscard]] bool IsValidWsProxyCustomDomain(const QString &domain);
[[nodiscard]] QString M3VariantToString(int variant);
[[nodiscard]] int M3VariantFromString(const QString &str);
[[nodiscard]] QString M3VariantTitle(int variant, bool isRu);

void CheckGoOffline(not_null<Main::Session*> session);
bool MaybeShowStoryGhostAlert(
	not_null<Window::SessionController*> controller,
	Fn<void()> callback);

[[nodiscard]] bool AreDeletedMessagesHidden();
void SetDeletedMessagesHidden(bool hidden);
void ToggleDeletedMessagesHidden(Window::SessionController *controller = nullptr);

enum class SpyEntryKind : int {
	Deleted = 0,
	Edited = 1,
	Ttl = 2,
};

struct SpyArchiveEntry {
	uint64 peerId = 0;
	int64 msgId = 0;
	QString peerTitle;
	QString senderName;
	QString text;
	int64 deletedAt = 0;
	SpyEntryKind kind = SpyEntryKind::Deleted;
};

void RecordDeletedMessage(const SpyArchiveEntry &entry);
void RecordEditedMessage(const SpyArchiveEntry &entry);
[[nodiscard]] std::vector<SpyArchiveEntry> GetSpyArchiveEntries();
[[nodiscard]] int GetSpyArchiveCount();
void RemoveSpyArchiveEntry(uint64 peerId, int64 msgId, int64 deletedAt);
void ClearSpyArchive();
void PruneSpyArchive();
void FlushSpyArchive();
[[nodiscard]] QString ExportSpyArchiveJson();
int ImportSpyArchiveJson(const QString &json);

[[nodiscard]] QString ExportConfigJson();
[[nodiscard]] QStringList DetectSecuritySensitiveConfigChanges(const QString &json);
bool ImportConfigJson(const QString &json);
void ResetConfigToDefaults();

bool OfferSplitOversizedFile(
	not_null<Window::SessionController*> controller,
	const QString &filePath,
	Fn<void(QStringList)> onSplitReady);

// GitHub Releases Auto-Updater (Setup + Portable with SHA-256 verification)
struct UpdateInfo {
	QString tagName;
	QString version;
	QString assetName;
	QString assetUrl;
	int64 assetSize = 0;
	QString sumsUrl;
	bool isPortable = false;
};

[[nodiscard]] QString CurrentDesktopVersion();
[[nodiscard]] std::optional<UpdateInfo> AvailableUpdate();
void CheckForUpdatesOnLaunch(not_null<Window::SessionController*> controller);
void CheckForUpdatesInteractive(
	not_null<Window::SessionController*> controller,
	bool showUpToDateToast = true);
void ShowUpdateDialog(
	not_null<Window::SessionController*> controller,
	const UpdateInfo &info);

// Cloud-synced & local Profile Banner + Exclusive PixelGram User Badge
struct RemoteProfileInfo {
	uint64 userId = 0;
	bool loaded = false;
	bool exists = false;
	bool badgeEnabled = false;
	QString badgeStyle = u"cherry"_q;
	QString platform; // "windows" | "android"
	QString bannerType = u"none"_q;
	uint32 bannerColor = 0xFF98264E;
	uint32 bannerColor2 = 0xFF3E0019;
	QString bannerPattern = u"none"_q;
	QString bannerMediaPath;
	int64 updatedAt = 0;
};

[[nodiscard]] bool IsPixelGramDeveloper(const UserData *user);
[[nodiscard]] bool IsPixelGramDonor(const UserData *user);
[[nodiscard]] bool IsPixelGramAuraUserId(uint64 userId);
[[nodiscard]] bool IsPixelGramAuraUser(const UserData *user);
[[nodiscard]] bool CanUseDonorExclusive(const UserData *user);
[[nodiscard]] bool IsDevBannerPattern(const QString &pattern);
[[nodiscard]] bool IsDonorBannerPattern(const QString &pattern);
[[nodiscard]] bool IsFreeAnimatedBannerPattern(const QString &pattern);
[[nodiscard]] bool IsAnimatedExclusiveBannerPattern(const QString &pattern);
[[nodiscard]] QString ResolveEffectiveBadgeStyle(
	const UserData *user,
	const QString &rawStyle);
void SyncDonorsIfNeeded(bool force = false);
void SyncSelfProfileToCloud(uint64 selfUserId);
void PullOrSyncSelfProfile(uint64 selfUserId, bool force = false);
void RequestRemoteProfile(uint64 userId, bool force = false);
void RequestRemoteBadgeOnly(uint64 userId, bool force = false);
[[nodiscard]] std::optional<RemoteProfileInfo> CachedProfileForUser(
	uint64 userId,
	bool isSelf);
[[nodiscard]] std::optional<QString> CachedBadgeStyleForUser(
	const UserData *user);
[[nodiscard]] rpl::producer<uint64> ProfileUpdated();
[[nodiscard]] bool PrepareBannerMediaFile(
	const QString &sourcePath,
	QString &outLocalPath,
	QString &outType,
	QString &outError);
void PaintPixelGramBadge(
	QPainter &p,
	QRectF rect,
	const QString &style,
	bool hovered = false);
void PaintProfileBanner(
	QPainter &p,
	QRect rect,
	const RemoteProfileInfo &info,
	const QImage &mediaFrame = QImage(),
	float64 opacity = 1.0,
	QColor fadeBgColor = QColor(),
	bool allowDevExclusive = false,
	bool allowDonorExclusive = false);
void PaintFallbackProfileBackdrop(
	QPainter &p,
	QRect rect,
	float64 opacity = 1.0,
	QColor fadeBgColor = QColor());
void ShowUserBadgeBox(
	not_null<Window::SessionController*> controller,
	not_null<UserData*> user,
	const RemoteProfileInfo &info);
void ShowProfileBannerBox(
	not_null<Window::SessionController*> controller,
	uint64 selfUserId,
	Fn<void()> onSaved = nullptr);
void ShowSupportProjectBox(
	not_null<Window::SessionController*> controller);

// Auto-Reply engine
void HandleIncomingAutoReply(HistoryItem *item);
[[nodiscard]] QString FormatAutoReplyTime(int minuteOfDay);
[[nodiscard]] int ParseAutoReplyTime(const QString &text, int fallbackMinute);
[[nodiscard]] QString FormatAutoReplyDays(int daysMask);
[[nodiscard]] QString FormatAutoReplyRuleSummary(const Config::AutoReplyRule &rule);

// Local unlimited pinned chats
[[nodiscard]] bool IsLocalPinnedChat(uint64 selfUid, int folderId, uint64 peerId);
void SetLocalPinnedChat(uint64 selfUid, int folderId, uint64 peerId, bool pinned);
[[nodiscard]] QVector<uint64> GetLocalPinnedChats(uint64 selfUid, int folderId);

// DM Chat Streaks (consecutive active days in private chats)
struct DmStreakInfo {
	int days = 0;
	bool activeToday = false;
};
void RecordDmStreakMessage(uint64 selfUid, uint64 peerUid, int64 dateSec);
void MaybeResolveDmStreak(
	not_null<Main::Session*> session,
	not_null<UserData*> user,
	int64 hintDateSec = 0);
[[nodiscard]] std::optional<DmStreakInfo> GetDmStreak(uint64 selfUid, uint64 peerUid);
[[nodiscard]] QString FormatDmStreakBadge(uint64 selfUid, uint64 peerUid);

// Per-Chat Passcode Lock (salted SHA-256, PIN 4/6 or Password)
[[nodiscard]] bool ChatLockHasPin();
[[nodiscard]] bool ChatLockIsLocked(uint64 peerId);
[[nodiscard]] bool ChatLockNeedsUnlock(uint64 peerId);
void ChatLockMarkUnlocked(uint64 peerId);
void ChatLockOnChatExit(uint64 peerId);
void ChatLockOnAppBackground();
void ChatLockClearUnlocks();
[[nodiscard]] int ChatLockLockedCount();
[[nodiscard]] QString ChatLockAutoLockLabel(int64 ms);
void ShowChatLockSetPinBox(
	not_null<Window::SessionController*> controller,
	Fn<void()> onSuccess = nullptr);
void ShowChatLockVerifyBox(
	not_null<Window::SessionController*> controller,
	const QString &title,
	Fn<void()> onSuccess);
void ToggleChatLockForPeer(
	not_null<Window::SessionController*> controller,
	uint64 peerId,
	const QString &peerName);
void ShowChatLockSettingsBox(
	not_null<Window::SessionController*> controller);

} // namespace PixelGram
