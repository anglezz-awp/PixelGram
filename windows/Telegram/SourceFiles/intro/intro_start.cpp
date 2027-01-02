/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "intro/intro_start.h"

#include "intro/intro_qr.h"
#include "intro/pixelgram_setup.h"
#include "boxes/abstract_box.h"
#include "core/application.h"
#include "core/core_settings.h"
#include "data/data_user.h"
#include "main/main_session.h"
#include "settings/pixelgram_performance.h"
#include "settings/pixelgram_settings.h"
#include "ui/layers/generic_box.h"
#include "ui/painter.h"
#include "ui/pixelgram_avatar_shapes.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/ui_utility.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/checkbox.h"
#include "window/themes/window_theme.h"
#include "window/window_controller.h"
#include "window/window_session_controller.h"
#include "styles/style_boxes.h"
#include "styles/style_intro.h"
#include "styles/style_layers.h"
#include "styles/style_menu_icons.h"
#include "lang/lang_keys.h"
#include "main/main_account.h"
#include "main/main_app_config.h"
#include "storage/localstorage.h"

#include <QtGui/QPainterPath>
#include <QtGui/QWindow>
#include <QtWidgets/QApplication>

namespace Intro {
namespace {

using PixelGram::Tr;

class SetupButton final : public Ui::AbstractButton {
public:
	SetupButton(QWidget *parent, const QString &name)
	: AbstractButton(parent) {
		setAccessibleName(name);
		setPointerCursor(true);
		setFocusPolicy(Qt::StrongFocus);
	}

	Fn<void(QPainter&, QRect, bool, bool)> draw;
	double hoverRadius = -1.0;
	bool customHover = false;

protected:
	void paintEvent(QPaintEvent *) override {
		auto p = QPainter(this);
		auto hq = PainterHighQualityEnabler(p);
		p.setPen(Qt::NoPen);
		const auto over = isOver() || hasFocus();
		const auto down = isDown();
		if (draw) {
			draw(p, rect(), over, down);
		}
		if (!customHover && (over || down)) {
			auto color = st::windowFg->c;
			color.setAlpha(down ? 30 : 15);
			p.setPen(Qt::NoPen);
			p.setBrush(color);
			const auto r = (hoverRadius >= 0.0) ? hoverRadius : (height() / 2.0);
			p.drawRoundedRect(rect(), r, r);
		}
	}
};

struct SetupAccentSwatch {
	const char16_t *ru;
	const char16_t *en;
	uint32 argb;
};

constexpr SetupAccentSwatch kSetupAccentSwatches[] = {
	{ u"Лаванда", u"Lavender", 0xFF917BBD },
	{ u"Коралл", u"Coral", 0xFFE06C75 },
	{ u"Небесный\n8 Pro", u"Bay\n8 Pro", 0xFF4F93F2 },
	{ u"Оливковый\n7 Pro", u"Hazel\n7 Pro", 0xFF7B8E47 },
	{ u"Бежевый\n6 Pro", u"Sunny\n6 Pro", 0xFFD6C09D },
	{ u"Розовый\n11", u"Hibiscus\n11", 0xFFEC5E96 },
	{ u"Обсидиан\n9 Pro", u"Obsidian\n9 Pro", 0xFF3E4552 },
	{ u"Каньон\n11 Pro", u"Canyon\n11 Pro", 0xFFD86642 },
	{ u"Индиго\n10", u"Indigo\n10", 0xFF4E62E0 },
	{ u"Аква\n10", u"Aqua\n10", 0xFF2CA8C9 },
	{ u"Мята\n8", u"Mint\n8", 0xFF2EB688 },
	{ u"Ирис\n9a", u"Iris\n9a", 0xFFB068D6 },
};

struct SetupVariantItem {
	int id;
	const char16_t *label;
};

constexpr SetupVariantItem kSetupVariants[] = {
	{ 0, u"Tonal Spot" },
	{ 1, u"Expressive" },
	{ 3, u"Vibrant" },
	{ 5, u"Monochrome" },
	{ 9, u"OLED" },
	{ 4, u"Neutral" },
	{ 8, u"Content" },
	{ 7, u"Fidelity" },
	{ 6, u"Rainbow" },
	{ 2, u"Fruit Salad" },
};

struct SetupChatBgItem {
	int mode;
	const char16_t *ru;
	const char16_t *en;
};

constexpr SetupChatBgItem kSetupChatBgs[] = {
	{ 0, u"Стандартный", u"Default" },
	{ 1, u"Сетка", u"Grid" },
	{ 2, u"Градиент", u"Gradient" },
	{ 3, u"Однотонный", u"Solid" },
	{ 4, u"Точки", u"Dots" },
	{ 5, u"Диагональ", u"Diagonal" },
	{ 6, u"Волны", u"Waves" },
	{ 7, u"Круги", u"Circles" },
};

struct SetupAvatarShapeItem {
	PixelGram::AvatarShape shape;
	const char16_t *ru;
	const char16_t *en;
};

constexpr SetupAvatarShapeItem kSetupAvatarShapes[] = {
	{ PixelGram::AvatarShape::Circle, u"Круг", u"Circle" },
	{ PixelGram::AvatarShape::Squircle, u"Сквиркл", u"Squircle" },
	{ PixelGram::AvatarShape::Cookie, u"Печенька", u"Cookie" },
	{ PixelGram::AvatarShape::Sunflower, u"Цветок", u"Flower" },
	{ PixelGram::AvatarShape::Clover, u"Клевер", u"Clover" },
	{ PixelGram::AvatarShape::Hexagon, u"Гексагон", u"Hexagon" },
};

struct SetupBannerPreset {
	const char16_t *ru;
	const char16_t *en;
	const char16_t *type;
	const char16_t *pattern;
};

constexpr SetupBannerPreset kSetupBannerPresets[] = {
	{ u"Нет", u"None", u"none", u"none" },
	{ u"Сплошной", u"Solid", u"solid", u"none" },
	{ u"Сетка", u"Grid", u"pattern", u"grid" },
	{ u"Волны", u"Waves", u"pattern", u"waves" },
	{ u"Точки", u"Dots", u"pattern", u"dots" },
};

struct SetupState {
	int step = 0; // 0=Basics, 1=Theme&Bg, 2=Profile, 3=Finale
	bool typing = PixelGram::CurrentConfig().typingAnimation;
	bool uiSounds = PixelGram::CurrentConfig().uiSounds;
	bool snowInChat = PixelGram::CurrentConfig().snowInChat;
	int chatBgMode = PixelGram::CurrentConfig().chatBgMode;
	int selectedScale = cConfigScale();
	int mode = [] {
		const auto actualDark = Window::Theme::IsNightMode();
		const auto &s = Core::App().settings();
		if (s.systemDarkModeEnabled()
			&& s.systemDarkMode().value_or(actualDark) == actualDark) {
			return 0;
		}
		return actualDark ? 2 : 1;
	}();
	int variant = std::clamp(PixelGram::CurrentConfig().m3ColorSchemeVariant, 0, 9);
	QColor seed = PixelGram::GetM3SeedColor();
	PixelGram::M3SchemeRoles colors;

	[[nodiscard]] bool targetDark() const {
		const auto &settings = Core::App().settings();
		return (mode == 0)
			? settings.systemDarkMode().value_or(Window::Theme::IsNightMode())
			: (mode == 2);
	}

	void refreshColors() {
		const auto &cfg = PixelGram::CurrentConfig();
		colors = PixelGram::GenerateM3SchemeFromSeed(
			seed, targetDark(), variant, cfg.m3ContrastLevel);
	}

	void applyAppearanceLive() const {
		auto &settings = Core::App().settings();
		auto &cfg = PixelGram::CurrentConfig();
		cfg.m3SeedColor = seed.rgba();
		cfg.m3ColorSchemeVariant = variant;
		cfg.chatBgMode = chatBgMode;
		cfg.snowInChat = snowInChat;
		cfg.materialPalette = true;
		settings.setSystemAccentColorEnabled(false);

		const auto dark = targetDark();
		if (!Window::Theme::Background()->editingTheme()) {
			settings.setSystemDarkModeEnabled(false);
			if (dark != Window::Theme::IsNightMode()) {
				Window::Theme::ToggleNightMode();
				Window::Theme::KeepApplied();
				if (dark != Window::Theme::IsNightMode()) {
					Window::Theme::SetNightModeValue(dark);
				}
			}
			if (mode == 0) {
				settings.setSystemDarkModeEnabled(true);
			}
		}
		PixelGram::ApplyM3Scheme(seed, dark);
	}

	void applyAllAndSave() const {
		auto &cfg = PixelGram::CurrentConfig();
		cfg.typingAnimation = typing;
		cfg.uiSounds = uiSounds;
		cfg.chatBgMode = chatBgMode;
		cfg.snowInChat = snowInChat;
		applyAppearanceLive();
		PixelGram::FinishInitialSetup();
		PixelGram::SaveConfig();
		const auto scaleChanged = (cEvalScale(selectedScale) != cEvalScale(cConfigScale()));
		if (selectedScale != cConfigScale()) {
			cSetConfigScale(selectedScale);
			Local::writeSettings();
		}
		Core::App().saveSettingsDelayed();
		if (scaleChanged) {
			cSetRestarting(true);
			cSetRestartingToSettings(false);
			Core::Quit();
		}
	}
};

void PaintBubbleWithCorner(
		QPainter &p,
		const QRectF &rect,
		double radius,
		double tailCorner,
		bool rightTail) {
	const auto x = rect.x();
	const auto y = rect.y();
	const auto w = rect.width();
	const auto h = rect.height();
	const auto r = std::min(radius, std::min(w, h) / 2.0);
	const auto rBL = rightTail ? r : std::min(tailCorner, r);
	const auto rBR = rightTail ? std::min(tailCorner, r) : r;

	QPainterPath path;
	path.moveTo(x + r, y);
	path.lineTo(x + w - r, y);
	path.quadTo(x + w, y, x + w, y + r);
	path.lineTo(x + w, y + h - rBR);
	path.quadTo(x + w, y + h, x + w - rBR, y + h);
	path.lineTo(x + rBL, y + h);
	path.quadTo(x, y + h, x, y + h - rBL);
	path.lineTo(x, y + r);
	path.quadTo(x, y, x + r, y);
	path.closeSubpath();
	p.drawPath(path);
}

void PaintRealChatPreview(
		QPainter &p,
		QRect area,
		const SetupState &st,
		QWidget *repaintHost) {
	const auto &cfg = PixelGram::CurrentConfig();
	const auto &c = st.colors;
	const auto isDark = st.targetDark();
	const auto radius = double(style::ConvertScale(18));

	QPainterPath clip;
	clip.addRoundedRect(QRectF(area), radius, radius);
	p.save();
	p.setClipPath(clip);

	// 1. Exact real chat background
	if (st.chatBgMode == 0
		|| !PixelGram::PaintChatBackground(p, area, area, st.chatBgMode, cfg.chatBgImagePath)) {
		p.fillRect(area, c.surfaceContainerLowest);
	}

	// 2. Real snowfall overlay when enabled (and not LiteMode)
	if (st.snowInChat && !PixelGram::LiteMode()) {
		PixelGram::PaintSnowfall(p, area, isDark, false, repaintHost);
	}

	// 3. Mini real chat top bar
	const auto topH = style::ConvertScale(36);
	const auto topRect = QRect(area.x(), area.y(), area.width(), topH);
	auto barBg = c.surfaceContainer;
	barBg.setAlpha(232);
	p.fillRect(topRect, barBg);
	auto sep = c.outlineVariant;
	sep.setAlpha(90);
	p.fillRect(area.x(), topRect.bottom(), area.width(), 1, sep);

	const auto avPad = style::ConvertScale(10);
	const auto avSz = style::ConvertScale(24);
	const auto avRect = QRect(area.x() + avPad, area.y() + (topH - avSz) / 2, avSz, avSz);
	p.save();
	p.setClipPath(PixelGram::AvatarShapePath(QRectF(avRect), cfg.avatarShape, cfg.avatarCornerRadius));
	p.fillRect(avRect, c.primaryContainer);
	p.restore();
	auto avFont = st::semiboldFont->f;
	avFont.setPixelSize(std::max(style::ConvertScale(11), 1));
	p.setFont(avFont);
	p.setPen(c.onPrimaryContainer);
	p.drawText(avRect, Qt::AlignCenter, u"P"_q);

	const auto titleX = avRect.right() + style::ConvertScale(8);
	auto tFont = st::semiboldFont->f;
	tFont.setPixelSize(std::max(style::ConvertScale(12), 1));
	p.setFont(tFont);
	p.setPen(c.onSurface);
	p.drawText(
		QRect(titleX, area.y() + style::ConvertScale(4), area.right() - titleX - avPad, style::ConvertScale(15)),
		Qt::AlignLeft | Qt::AlignVCenter,
		u"PixelGram"_q);

	auto sFont = st::normalFont->f;
	sFont.setPixelSize(std::max(style::ConvertScale(10), 1));
	p.setFont(sFont);
	p.setPen(c.onSurfaceVariant);
	const auto statusText = Tr(u"в сети • %1"_q, u"online • %1"_q)
		.arg(PixelGram::M3VariantTitle(st.variant, false));
	p.drawText(
		QRect(titleX, area.y() + style::ConvertScale(19), area.right() - titleX - avPad, style::ConvertScale(13)),
		Qt::AlignLeft | Qt::AlignVCenter,
		statusText);

	// 4. Real message bubbles (1:1 kMappingTable colors: msgInBg=surfaceContainerHigh, msgOutBg=primaryContainer)
	const auto bPadX = style::ConvertScale(12);
	const auto bH = style::ConvertScale(32);
	const auto bR = double(style::ConvertScale(15));
	const auto tailR = double(style::ConvertScale(5));
	auto msgFont = st::normalFont->f;
	msgFont.setPixelSize(std::max(style::ConvertScale(12), 1));
	auto timeFont = st::normalFont->f;
	timeFont.setPixelSize(std::max(style::ConvertScale(10), 1));
	const auto msgFm = QFontMetrics(msgFont);
	const auto timeFm = QFontMetrics(timeFont);

	// Incoming message (left)
	const auto inMsg = Tr(u"Привет! Как новый PixelGram?"_q, u"Hey! How's the new PixelGram?"_q);
	const auto inTime = u"18:42"_q;
	const auto inW = std::min(
		msgFm.horizontalAdvance(inMsg) + timeFm.horizontalAdvance(inTime) + style::ConvertScale(30),
		area.width() - style::ConvertScale(48));
	const auto inRect = QRectF(
		area.x() + style::ConvertScale(12),
		topRect.bottom() + style::ConvertScale(12),
		inW,
		bH);
	p.setPen(Qt::NoPen);
	p.setBrush(c.surfaceContainerHigh); // exact msgInBg
	PaintBubbleWithCorner(p, inRect, bR, tailR, false);

	p.setFont(msgFont);
	p.setPen(c.onSurface); // exact historyTextInFg
	p.drawText(
		inRect.adjusted(bPadX, 0, -timeFm.horizontalAdvance(inTime) - style::ConvertScale(14), 0),
		Qt::AlignLeft | Qt::AlignVCenter,
		inMsg);
	auto inDateColor = c.onSurfaceVariant;
	inDateColor.setAlpha(180); // exact msgInDateFg
	p.setFont(timeFont);
	p.setPen(inDateColor);
	p.drawText(
		inRect.adjusted(0, 0, -style::ConvertScale(10), -style::ConvertScale(4)),
		Qt::AlignRight | Qt::AlignBottom,
		inTime);

	// Outgoing message (right)
	const auto outMsg = Tr(u"Огонь, цвета 1 в 1!"_q, u"Clean, exact colors!"_q);
	const auto outTime = u"18:43"_q;
	const auto outChecks = u"✓✓"_q;
	const auto checksW = timeFm.horizontalAdvance(outChecks);
	const auto outTimeW = timeFm.horizontalAdvance(outTime);
	const auto outW = std::min(
		msgFm.horizontalAdvance(outMsg) + outTimeW + checksW + style::ConvertScale(34),
		area.width() - style::ConvertScale(48));
	const auto outRect = QRectF(
		area.right() - style::ConvertScale(12) - outW,
		inRect.bottom() + style::ConvertScale(8),
		outW,
		bH);
	p.setPen(Qt::NoPen);
	p.setBrush(c.primaryContainer); // exact msgOutBg
	PaintBubbleWithCorner(p, outRect, bR, tailR, true);

	p.setFont(msgFont);
	p.setPen(c.onPrimaryContainer); // exact historyTextOutFg
	p.drawText(
		outRect.adjusted(bPadX, 0, -(outTimeW + checksW + style::ConvertScale(18)), 0),
		Qt::AlignLeft | Qt::AlignVCenter,
		outMsg);
	auto outDateColor = c.onPrimaryContainer;
	outDateColor.setAlpha(180); // exact msgOutDateFg
	p.setFont(timeFont);
	p.setPen(outDateColor);
	p.drawText(
		outRect.adjusted(0, 0, -(checksW + style::ConvertScale(13)), -style::ConvertScale(4)),
		Qt::AlignRight | Qt::AlignBottom,
		outTime);
	p.setPen(c.primary); // exact historyOutIconFg
	p.drawText(
		outRect.adjusted(0, 0, -style::ConvertScale(9), -style::ConvertScale(4)),
		Qt::AlignRight | Qt::AlignBottom,
		outChecks);

	p.restore();

	// Crisp subtle border around preview card
	auto border = c.outlineVariant;
	border.setAlpha(115);
	p.setPen(QPen(border, 1.0));
	p.setBrush(Qt::NoBrush);
	p.drawRoundedRect(QRectF(area).adjusted(0.5, 0.5, -0.5, -0.5), radius, radius);
}

void PaintProfilePreview(
		QPainter &p,
		QRect area,
		const SetupState &st,
		const QString &displayName,
		bool allowDev,
		bool allowDonor) {
	const auto &cfg = PixelGram::CurrentConfig();
	const auto &c = st.colors;
	const auto radius = double(style::ConvertScale(18));

	QPainterPath clip;
	clip.addRoundedRect(QRectF(area), radius, radius);
	p.save();
	p.setClipPath(clip);
	p.fillRect(area, c.surfaceContainerHigh);

	PixelGram::RemoteProfileInfo info;
	info.exists = true;
	info.loaded = true;
	info.badgeEnabled = cfg.pixelgramBadgeEnabled;
	info.badgeStyle = cfg.pixelgramBadgeStyle;
	info.bannerType = cfg.profileBannerType;
	info.bannerColor = cfg.profileBannerColor;
	info.bannerColor2 = cfg.profileBannerColor2;
	info.bannerPattern = cfg.profileBannerPattern;
	info.bannerMediaPath = cfg.profileBannerLocalPath;

	const auto bannerH = style::ConvertScale(88);
	const auto bannerRect = QRect(area.x(), area.y(), area.width(), bannerH);
	if (info.bannerType != u"none"_q) {
		QImage img;
		if (info.bannerType == u"image"_q && !info.bannerMediaPath.isEmpty()) {
			img.load(info.bannerMediaPath);
		}
		PixelGram::PaintProfileBanner(
			p,
			bannerRect,
			info,
			img,
			1.0,
			c.surfaceContainerHigh,
			allowDev,
			allowDonor);
	} else {
		PixelGram::PaintFallbackProfileBackdrop(
			p,
			bannerRect,
			1.0,
			c.surfaceContainerHigh);
	}

	// Avatar + Name + Live PixelGram Badge
	const auto avSz = style::ConvertScale(54);
	const auto avX = area.x() + style::ConvertScale(16);
	const auto avY = area.bottom() - avSz - style::ConvertScale(14);
	const auto avRect = QRect(avX, avY, avSz, avSz);

	// Soft surface ring behind avatar
	p.save();
	p.setClipPath(PixelGram::AvatarShapePath(
		QRectF(avRect).adjusted(-3, -3, 3, 3),
		cfg.avatarShape,
		cfg.avatarCornerRadius));
	p.fillRect(avRect.adjusted(-4, -4, 4, 4), c.surfaceContainerHigh);
	p.restore();

	p.save();
	p.setClipPath(PixelGram::AvatarShapePath(QRectF(avRect), cfg.avatarShape, cfg.avatarCornerRadius));
	p.fillRect(avRect, c.primaryContainer);
	p.restore();

	auto initFont = st::semiboldFont->f;
	initFont.setPixelSize(std::max(style::ConvertScale(20), 1));
	p.setFont(initFont);
	p.setPen(c.onPrimaryContainer);
	const auto initial = displayName.isEmpty() ? u"P"_q : displayName.left(1).toUpper();
	p.drawText(avRect, Qt::AlignCenter, initial);

	const auto nameX = avRect.right() + style::ConvertScale(12);
	auto nameFont = st::semiboldFont->f;
	nameFont.setPixelSize(std::max(style::ConvertScale(15), 1));
	const auto nameFm = QFontMetrics(nameFont);
	const auto maxNameW = area.right() - nameX - style::ConvertScale(42);
	const auto elidedName = nameFm.elidedText(displayName, Qt::ElideRight, std::max(40, maxNameW));
	const auto nameY = avY + style::ConvertScale(8);
	p.setFont(nameFont);
	p.setPen(c.onSurface);
	p.drawText(QRect(nameX, nameY, maxNameW, style::ConvertScale(20)), Qt::AlignLeft | Qt::AlignVCenter, elidedName);

	if (cfg.pixelgramBadgeEnabled) {
		const auto badgeSz = style::ConvertScale(18);
		const auto badgeX = nameX + nameFm.horizontalAdvance(elidedName) + style::ConvertScale(6);
		const auto badgeRect = QRectF(badgeX, nameY + style::ConvertScale(1), badgeSz, badgeSz);
		PixelGram::PaintPixelGramBadge(p, badgeRect, cfg.pixelgramBadgeStyle, false);
	}

	auto subFont = st::normalFont->f;
	subFont.setPixelSize(std::max(style::ConvertScale(11), 1));
	p.setFont(subFont);
	p.setPen(c.onSurfaceVariant);
	p.drawText(
		QRect(nameX, nameY + style::ConvertScale(22), area.right() - nameX - style::ConvertScale(12), style::ConvertScale(16)),
		Qt::AlignLeft | Qt::AlignVCenter,
		Tr(u"в сети • PixelGram Desktop"_q, u"online • PixelGram Desktop"_q));

	p.restore();

	auto border = c.outlineVariant;
	border.setAlpha(115);
	p.setPen(QPen(border, 1.0));
	p.setBrush(Qt::NoBrush);
	p.drawRoundedRect(QRectF(area).adjusted(0.5, 0.5, -0.5, -0.5), radius, radius);
}

void SetupContent(
		not_null<Ui::GenericBox*> box,
		not_null<Window::Controller*> controller) {
	box->setStyle(st::peerQrBox);
	box->setNoContentMargin(true);

	const auto modalW = style::ConvertScale(488);
	const auto pad = style::ConvertScale(20);
	const auto gap = style::ConvertScale(8);
	const auto chipGap = style::ConvertScale(6);
	const auto w = modalW - 2 * pad;
	const auto headerH = style::ConvertScale(22);
	const auto headingH = style::ConvertScale(34);
	const auto chatPreviewH = style::ConvertScale(136);
	const auto profilePreviewH = style::ConvertScale(138);
	const auto scaleCardH = style::ConvertScale(82);
	const auto rowH = style::ConvertScale(52);
	const auto actionH = style::ConvertScale(40);

	const auto previewTop = pad + headerH + headingH;
	const auto optionsTop = previewTop + chatPreviewH + style::ConvertScale(12);
	const auto profileOptionsTop = previewTop + profilePreviewH + style::ConvertScale(12);

	// Step 0 (UI Scale + Basics)
	const auto step0OptionsTop = scaleCardH + gap;
	const auto step0BodyH = step0OptionsTop + rowH * 3 + gap * 2;
	const auto step0Height = optionsTop + step0BodyH + style::ConvertScale(14) + actionH + pad;

	// Step 1 (Theme, Palette, 12 Accent Colors, Chat Bg, Snow)
	const auto modeH = style::ConvertScale(34);
	const auto secLblH = style::ConvertScale(16);
	const auto chipH = style::ConvertScale(26);
	const auto variantLblTop = modeH + style::ConvertScale(8);
	const auto variantGridTop = variantLblTop + secLblH + style::ConvertScale(4);
	const auto variantGridH = chipH * 2 + chipGap;
	const auto colorLblTop = variantGridTop + variantGridH + style::ConvertScale(8);
	const auto colorGridTop = colorLblTop + secLblH + style::ConvertScale(4);
	const auto colorCellH = style::ConvertScale(56);
	const auto colorGridH = colorCellH * 2;
	const auto bgLblTop = colorGridTop + colorGridH + style::ConvertScale(6);
	const auto bgGridTop = bgLblTop + secLblH + style::ConvertScale(4);
	const auto bgGridH = chipH * 2 + chipGap;
	const auto snowTop = bgGridTop + bgGridH + style::ConvertScale(8);
	const auto snowH = style::ConvertScale(44);
	const auto step1BodyH = snowTop + snowH;
	const auto step1Height = optionsTop + step1BodyH + style::ConvertScale(12) + actionH + pad;

	// Step 2 (Profile: Banner, Quick Presets, Badge, Badge Style, Avatar Shape)
	const auto bannerRowH = style::ConvertScale(50);
	const auto presetTop = bannerRowH + style::ConvertScale(6);
	const auto badgeRowTop = presetTop + chipH + style::ConvertScale(8);
	const auto badgeStyleTop = badgeRowTop + bannerRowH + style::ConvertScale(6);
	const auto avatarLblTop = badgeStyleTop + chipH + style::ConvertScale(8);
	const auto avatarGridTop = avatarLblTop + secLblH + style::ConvertScale(4);
	const auto step2BodyH = avatarGridTop + chipH;
	const auto step2Height = profileOptionsTop + step2BodyH + style::ConvertScale(14) + actionH + pad;

	// Step 3 (Finale)
	const auto step3Height = style::ConvertScale(392);

	box->setWidth(modalW);
	const auto root = box->addRow(object_ptr<Ui::RpWidget>(box), QMargins());
	root->resize(modalW, step0Height);
	const auto state = root->lifetime().make_state<SetupState>();

	const auto selfUser = [&]() -> UserData* {
		if (const auto sc = controller->sessionController()) {
			return sc->session().user();
		}
		return nullptr;
	}();
	const auto displayName = selfUser ? selfUser->name() : u"PixelGram"_q;
	const auto allowDev = PixelGram::IsPixelGramDeveloper(selfUser);
	const auto allowDonor = PixelGram::CanUseDonorExclusive(selfUser);
	const auto syncCloudIfLoggedIn = [=] {
		if (const auto sc = controller->sessionController()) {
			PixelGram::SyncSelfProfileToCloud(sc->session().userId().bare);
		}
	};

	const auto page0 = Ui::CreateChild<Ui::RpWidget>(root);
	const auto page1 = Ui::CreateChild<Ui::RpWidget>(root);
	const auto page2 = Ui::CreateChild<Ui::RpWidget>(root);
	const auto page3 = Ui::CreateChild<Ui::RpWidget>(root);
	page0->setGeometry(pad, optionsTop, w, step0BodyH);
	page1->setGeometry(pad, optionsTop, w, step1BodyH);
	page2->setGeometry(pad, profileOptionsTop, w, step2BodyH);
	page3->setGeometry(0, 0, modalW, step3Height);

	root->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(root);
		auto hq = PainterHighQualityEnabler(p);
		const auto &c = state->colors;
		p.setPen(Qt::NoPen);
		p.setBrush(c.surface);
		p.drawRoundedRect(root->rect(), st::boxRadius, st::boxRadius);

		// 4-step segmented progress pills at top right
		const auto pillW = style::ConvertScale(22);
		const auto pillActiveW = style::ConvertScale(32);
		const auto pillH = style::ConvertScale(6);
		auto px = pad + w;
		for (auto i = 3; i >= 0; --i) {
			const auto pw = (i == state->step) ? pillActiveW : pillW;
			px -= pw;
			p.setBrush(i <= state->step ? c.primary : c.surfaceContainerHighest);
			p.drawRoundedRect(
				QRectF(px, pad + (headerH - pillH) / 2.0, pw, pillH),
				pillH / 2.0,
				pillH / 2.0);
			px -= chipGap;
		}

		if (state->step < 3) {
			p.setFont(st::pgSetupLabel);
			p.setPen(c.primary);
			p.drawText(QRect(pad, pad, w / 2, headerH),
				Qt::AlignVCenter | Qt::AlignLeft, u"PixelGram"_q);

			p.setPen(c.onSurface);
			p.setFont(st::pgSetupHeading);
			const auto title = (state->step == 0)
				? Tr(u"Добро пожаловать!"_q, u"Welcome!"_q)
				: (state->step == 1)
					? Tr(u"Тема, фон и цвет"_q, u"Theme, background & color"_q)
					: Tr(u"Профиль PixelGram"_q, u"PixelGram Profile"_q);
			p.drawText(QRect(pad, pad + headerH, w, headingH),
				Qt::AlignLeft | Qt::AlignVCenter, title);

			if (state->step == 0 || state->step == 1) {
				PaintRealChatPreview(
					p,
					QRect(pad, previewTop, w, chatPreviewH),
					*state,
					root);
			} else if (state->step == 2) {
				PaintProfilePreview(
					p,
					QRect(pad, previewTop, w, profilePreviewH),
					*state,
					displayName,
					allowDev,
					allowDonor);
			}
		}
	}, root->lifetime());

	page1->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(page1);
		auto hq = PainterHighQualityEnabler(p);
		const auto &c = state->colors;
		auto lblFont = st::semiboldFont->f;
		lblFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		p.setFont(lblFont);
		p.setPen(c.onSurfaceVariant);
		p.drawText(QRect(style::ConvertScale(2), variantLblTop, w, secLblH),
			Qt::AlignLeft | Qt::AlignVCenter,
			Tr(u"Стиль палитры (Material You)"_q, u"Palette style (Material You)"_q));
		p.drawText(QRect(style::ConvertScale(2), colorLblTop, w, secLblH),
			Qt::AlignLeft | Qt::AlignVCenter,
			Tr(u"Цвет акцента"_q, u"Accent color"_q));
		p.drawText(QRect(style::ConvertScale(2), bgLblTop, w, secLblH),
			Qt::AlignLeft | Qt::AlignVCenter,
			Tr(u"Фон чата"_q, u"Chat background"_q));
	}, page1->lifetime());

	page2->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(page2);
		auto hq = PainterHighQualityEnabler(p);
		const auto &c = state->colors;
		auto lblFont = st::semiboldFont->f;
		lblFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		p.setFont(lblFont);
		p.setPen(c.onSurfaceVariant);
		p.drawText(QRect(style::ConvertScale(2), avatarLblTop, w, secLblH),
			Qt::AlignLeft | Qt::AlignVCenter,
			Tr(u"Форма аватаров"_q, u"Avatar shape"_q));
	}, page2->lifetime());

	// Step 3 (Finale) painting
	page3->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(page3);
		auto hq = PainterHighQualityEnabler(p);
		const auto &c = state->colors;

		// Soft Material You ambient glow behind emblem
		const auto cx = modalW / 2.0;
		const auto emblemY = style::ConvertScale(108);
		auto glow = QRadialGradient(QPointF(cx, emblemY), style::ConvertScale(110));
		auto g0 = c.primary;
		g0.setAlpha(42);
		auto g1 = c.primary;
		g1.setAlpha(0);
		glow.setColorAt(0.0, g0);
		glow.setColorAt(1.0, g1);
		p.setPen(Qt::NoPen);
		p.setBrush(glow);
		p.drawEllipse(QPointF(cx, emblemY), style::ConvertScale(110), style::ConvertScale(110));

		// Expressive 10-petal scalloped emblem
		const auto embR = double(style::ConvertScale(34));
		p.save();
		p.translate(cx, emblemY);
		p.setBrush(c.primaryContainer);
		for (auto i = 0; i != 5; ++i) {
			p.rotate(36);
			p.drawRoundedRect(QRectF(-embR, -embR * 0.44, embR * 2.0, embR * 0.88), embR * 0.44, embR * 0.44);
		}
		p.restore();
		const auto &icon = st::menuIconShowInChat;
		icon.paint(
			p,
			int(cx) - icon.width() / 2,
			int(emblemY) - icon.height() / 2,
			modalW,
			c.onPrimaryContainer);

		// Line 1: smaller, dimmer
		auto subFont = st::normalFont->f;
		subFont.setPixelSize(std::max(style::ConvertScale(17), 1));
		p.setFont(subFont);
		p.setPen(c.onSurfaceVariant);
		p.drawText(
			QRect(pad, style::ConvertScale(164), w, style::ConvertScale(26)),
			Qt::AlignHCenter | Qt::AlignVCenter,
			Tr(u"Приятного пользования"_q, u"Enjoy using"_q));

		// Line 2: larger, bolder, brighter
		auto brandFont = st::semiboldFont->f;
		brandFont.setPixelSize(std::max(style::ConvertScale(36), 1));
		brandFont.setWeight(QFont::Bold);
		p.setFont(brandFont);
		p.setPen(c.onSurface);
		p.drawText(
			QRect(pad, style::ConvertScale(192), w, style::ConvertScale(48)),
			Qt::AlignHCenter | Qt::AlignVCenter,
			u"PixelGram!"_q);
	}, page3->lifetime());

	const auto back = Ui::CreateChild<SetupButton>(root, QString());
	const auto next = Ui::CreateChild<SetupButton>(root, QString());
	const auto half = (w - gap) / 2;

	const auto refresh = [=] {
		state->refreshColors();
		const auto totalH = (state->step == 0)
			? step0Height
			: (state->step == 1)
				? step1Height
				: (state->step == 2)
					? step2Height
					: step3Height;
		const auto footerY = totalH - actionH - pad;
		root->resize(modalW, totalH);
		back->setGeometry(pad, footerY, half, actionH);
		next->setGeometry(pad + half + gap, footerY, w - half - gap, actionH);
		const auto showFooter = (state->step < 3);
		back->setVisible(showFooter);
		next->setVisible(showFooter);
		page0->setVisible(state->step == 0);
		page1->setVisible(state->step == 1);
		page2->setVisible(state->step == 2);
		page3->setVisible(state->step == 3);

		back->setAccessibleName(state->step == 0
			? Tr(u"Пропустить"_q, u"Skip"_q)
			: Tr(u"Назад"_q, u"Back"_q));
		next->setAccessibleName(Tr(u"Далее"_q, u"Next"_q));

		root->update();
		for (const auto child : root->findChildren<QWidget*>()) {
			child->update();
		}
	};

	// --- STEP 0: UI Scale (2K/4K friendly) + Performance & Feel ---
	{
		const auto dpr = [&] {
			if (const auto handle = controller->widget()->windowHandle()) {
				return handle->devicePixelRatio();
			}
			return float64(style::DevicePixelRatio());
		}();
		const auto scaleMin = style::kScaleMin;
		const auto scaleMax = style::MaxScaleForRatio(style::DevicePixelRatio());
		const auto formatScale = [=](int scale) {
			const auto eval = cEvalScale(scale);
			const auto pct = QString::number(base::SafeRound(eval * dpr)) + '%';
			return (scale == style::kScaleAuto)
				? Tr(u"Авто (%1)"_q, u"Auto (%1)"_q).arg(pct)
				: pct;
		};

		const auto scaleCard = Ui::CreateChild<Ui::RpWidget>(page0);
		scaleCard->setGeometry(0, 0, w, scaleCardH);
		scaleCard->paintRequest() | rpl::on_next([=] {
			auto p = QPainter(scaleCard);
			auto hq = PainterHighQualityEnabler(p);
			const auto &c = state->colors;
			p.setPen(Qt::NoPen);
			p.setBrush(c.surfaceContainerHigh);
			p.drawRoundedRect(scaleCard->rect(), style::ConvertScale(16), style::ConvertScale(16));

			p.setPen(c.onSurface);
			p.setFont(st::pgSetupLabel);
			p.drawText(
				QRect(2 * gap, style::ConvertScale(8), style::ConvertScale(180), style::ConvertScale(24)),
				Qt::AlignLeft | Qt::AlignVCenter,
				Tr(u"Масштаб интерфейса"_q, u"Interface scale"_q));

			const auto needsRestart = (cEvalScale(state->selectedScale) != cEvalScale(cConfigScale()));
			auto valFont = st::semiboldFont->f;
			valFont.setPixelSize(std::max(style::ConvertScale(12), 1));
			p.setFont(valFont);
			p.setPen(needsRestart ? c.primary : c.onSurfaceVariant);
			const auto rightPad = needsRestart ? style::ConvertScale(168) : style::ConvertScale(78);
			p.drawText(
				QRect(style::ConvertScale(185), style::ConvertScale(8), w - style::ConvertScale(185) - rightPad, style::ConvertScale(24)),
				Qt::AlignRight | Qt::AlignVCenter,
				formatScale(state->selectedScale));
		}, scaleCard->lifetime());

		const auto stepBtnSz = style::ConvertScale(26);
		const auto applyW = style::ConvertScale(84);
		const auto applyBtn = Ui::CreateChild<SetupButton>(scaleCard, Tr(u"Применить"_q, u"Apply"_q));
		const auto minusBtn = Ui::CreateChild<SetupButton>(scaleCard, u"-"_q);
		const auto plusBtn = Ui::CreateChild<SetupButton>(scaleCard, u"+"_q);

		const auto layoutScaleHeader = [=] {
			const auto needsRestart = (cEvalScale(state->selectedScale) != cEvalScale(cConfigScale()));
			applyBtn->setVisible(needsRestart);
			const auto y = style::ConvertScale(7);
			auto rx = w - style::ConvertScale(12);
			if (needsRestart) {
				rx -= applyW;
				applyBtn->setGeometry(rx, y, applyW, stepBtnSz);
				rx -= style::ConvertScale(6);
			}
			rx -= stepBtnSz;
			plusBtn->setGeometry(rx, y, stepBtnSz, stepBtnSz);
			rx -= (stepBtnSz + style::ConvertScale(4));
			minusBtn->setGeometry(rx, y, stepBtnSz, stepBtnSz);
			scaleCard->update();
			minusBtn->update();
			plusBtn->update();
			applyBtn->update();
		};

		applyBtn->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			p.setBrush(c.primary);
			p.drawRoundedRect(rect, rect.height() / 2.0, rect.height() / 2.0);
			auto f = st::semiboldFont->f;
			f.setPixelSize(std::max(style::ConvertScale(11), 1));
			p.setFont(f);
			p.setPen(c.onPrimary);
			p.drawText(rect, Qt::AlignCenter, Tr(u"Применить"_q, u"Apply"_q));
		};
		applyBtn->setClickedCallback([=] {
			cSetConfigScale(state->selectedScale);
			Local::writeSettings();
			PixelGram::SaveConfig();
			cSetRestarting(true);
			cSetRestartingToSettings(false);
			Core::Quit();
		});

		for (const auto pair : { std::pair{ minusBtn, -5 }, std::pair{ plusBtn, 5 } }) {
			const auto btn = pair.first;
			const auto delta = pair.second;
			btn->draw = [=](QPainter &p, QRect rect, bool, bool) {
				const auto &c = state->colors;
				p.setBrush(c.surfaceContainerHighest);
				p.drawEllipse(rect);
				auto f = st::semiboldFont->f;
				f.setPixelSize(std::max(style::ConvertScale(14), 1));
				p.setFont(f);
				p.setPen(c.onSurface);
				p.drawText(rect, Qt::AlignCenter, delta < 0 ? u"−"_q : u"+"_q);
			};
			btn->setClickedCallback([=] {
				const auto cur = cEvalScale(state->selectedScale);
				const auto nextVal = std::clamp(((cur + delta) / 5) * 5, scaleMin, scaleMax);
				state->selectedScale = nextVal;
				layoutScaleHeader();
				refresh();
			});
		}

		// 6 quick preset chips inside scaleCard
		const auto presets = std::array{
			style::kScaleAuto, 100, 125, 150, 165, 200
		};
		const auto pCount = int(presets.size());
		const auto pPadX = style::ConvertScale(12);
		const auto pRowW = w - 2 * pPadX;
		const auto pGap = style::ConvertScale(5);
		const auto pChipW = (pRowW - pGap * (pCount - 1)) / pCount;
		const auto pChipH = style::ConvertScale(26);
		const auto pChipY = style::ConvertScale(44);
		for (auto i = 0; i != pCount; ++i) {
			const auto rawScale = presets[i];
			const auto targetScale = (rawScale == style::kScaleAuto)
				? style::kScaleAuto
				: std::clamp(rawScale, scaleMin, scaleMax);
			const auto label = (rawScale == style::kScaleAuto)
				? Tr(u"Авто"_q, u"Auto"_q)
				: (QString::number(base::SafeRound(targetScale * dpr)) + '%');
			const auto b = Ui::CreateChild<SetupButton>(scaleCard, label);
			const auto x = pPadX + i * (pChipW + pGap);
			const auto bw = (i == pCount - 1) ? (pPadX + pRowW - x) : pChipW;
			b->setGeometry(x, pChipY, bw, pChipH);
			b->draw = [=](QPainter &p, QRect rect, bool, bool) {
				const auto &c = state->colors;
				const auto active = (rawScale == style::kScaleAuto)
					? (state->selectedScale == style::kScaleAuto)
					: (state->selectedScale != style::kScaleAuto
						&& cEvalScale(state->selectedScale) == targetScale);
				p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHighest);
				p.drawRoundedRect(rect, pChipH / 2.0, pChipH / 2.0);
				if (active) {
					p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
					p.setBrush(Qt::NoBrush);
					p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), pChipH / 2.0, pChipH / 2.0);
				}
				auto f = st::semiboldFont->f;
				f.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(f);
				p.setPen(active ? c.onSecondaryContainer : c.onSurface);
				p.drawText(rect, Qt::AlignCenter, label);
			};
			b->setClickedCallback([=] {
				state->selectedScale = targetScale;
				layoutScaleHeader();
				refresh();
			});
		}
		layoutScaleHeader();
	}

	enum class OptionKind { Lite, Typing, UiSounds };
	const auto option = [=](int top, QString label, QString detail, OptionKind kind) {
		const auto b = Ui::CreateChild<SetupButton>(page0, label);
		b->setGeometry(0, top, w, rowH);
		b->hoverRadius = double(style::ConvertScale(16));
		const auto initialChecked = (kind == OptionKind::Lite)
			? PixelGram::LiteMode()
			: (kind == OptionKind::Typing)
				? state->typing
				: state->uiSounds;
		const auto toggle = b->lifetime().make_state<Ui::ToggleView>(
			st::defaultToggle, initialChecked, [=] { b->update(); });
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto locked = (kind == OptionKind::Typing) && PixelGram::LiteMode();
			const auto size = toggle->getSize();
			const auto right = w - 2 * gap - size.width();
			p.setBrush(c.surfaceContainerHigh);
			p.drawRoundedRect(rect, style::ConvertScale(16), style::ConvertScale(16));
			if (locked) p.setOpacity(.55);
			p.setPen(c.onSurface);
			p.setFont(st::pgSetupLabel);
			p.drawText(QRect(2 * gap, style::ConvertScale(6), right - 3 * gap, rowH / 2 - style::ConvertScale(4)),
				Qt::AlignLeft | Qt::AlignVCenter, label);
			p.setFont(st::pgSetupSmall);
			p.setPen(c.onSurfaceVariant);
			const auto text = locked
				? Tr(u"Приостановлена для экономии"_q, u"Paused to save resources"_q)
				: detail;
			p.drawText(QRect(2 * gap, rowH / 2 - style::ConvertScale(1), right - 3 * gap, rowH / 2 - style::ConvertScale(5)),
				Qt::AlignLeft | Qt::AlignVCenter,
				st::pgSetupSmall->elided(text, right - 3 * gap));
			toggle->paint(p, right, (rowH - size.height()) / 2, w);
		};
		b->setClickedCallback([=] {
			if (kind == OptionKind::Lite) {
				PixelGram::SetLiteMode(!PixelGram::LiteMode());
				root->update();
			} else if (kind == OptionKind::Typing) {
				if (!PixelGram::LiteMode()) {
					state->typing = !state->typing;
					PixelGram::CurrentConfig().typingAnimation = state->typing;
					PixelGram::SaveConfig();
					toggle->setChecked(state->typing, anim::type::normal);
				}
			} else {
				state->uiSounds = !state->uiSounds;
				PixelGram::CurrentConfig().uiSounds = state->uiSounds;
				PixelGram::SaveConfig();
				toggle->setChecked(state->uiSounds, anim::type::normal);
			}
		});
		if (kind != OptionKind::UiSounds) {
			PixelGram::LiteModeValue() | rpl::on_next([=](bool enabled) {
				b->setDisabled(kind == OptionKind::Typing && enabled);
				toggle->setChecked(
					(kind == OptionKind::Lite) ? enabled : (!enabled && state->typing),
					anim::type::instant);
				b->update();
			}, b->lifetime());
		}
	};
	option(step0OptionsTop,
		Tr(u"Для слабых ПК"_q, u"Potato Mode"_q),
		Tr(u"Без эффектов и автозапуска видео"_q, u"Skip effects and video autoplay"_q),
		OptionKind::Lite);
	option(step0OptionsTop + rowH + gap,
		Tr(u"Анимация набора"_q, u"Typing animation"_q),
		Tr(u"Подсветка при вводе и стирании"_q, u"Highlight typing and erasing"_q),
		OptionKind::Typing);
	option(step0OptionsTop + (rowH + gap) * 2,
		Tr(u"Звуки интерфейса"_q, u"UI sound effects"_q),
		Tr(u"Лёгкие щелчки при нажатиях и действиях"_q, u"Subtle clicks on buttons and actions"_q),
		OptionKind::UiSounds);

	// --- STEP 1: Theme, Palette, 12 Colors, Chat Bg, Snow ---
	const auto modes = std::array{
		Tr(u"Системная"_q, u"System"_q),
		Tr(u"Светлая"_q, u"Light"_q),
		Tr(u"Тёмная"_q, u"Dark"_q) };
	const auto modeCellW = (w - gap * 2) / 3;
	for (auto i = 0; i != int(modes.size()); ++i) {
		const auto b = Ui::CreateChild<SetupButton>(page1, modes[i]);
		const auto x = i * (modeCellW + gap);
		const auto bw = (i == 2) ? (w - x) : modeCellW;
		b->setGeometry(x, 0, bw, modeH);
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto active = state->mode == i;
			p.setBrush(active ? c.primary : c.surfaceContainerHigh);
			p.drawRoundedRect(rect, modeH / 2.0, modeH / 2.0);
			p.setPen(active ? c.onPrimary : c.onSurface);
			p.setFont(st::semiboldFont);
			p.drawText(rect, Qt::AlignCenter, modes[i]);
		};
		b->setClickedCallback([=] {
			state->mode = i;
			state->applyAppearanceLive();
			refresh();
		});
	}

	// 10 Material You variants (5x2)
	constexpr auto kVarCols = 5;
	const auto chipW = (w - chipGap * (kVarCols - 1)) / kVarCols;
	for (auto idx = 0; idx != int(std::size(kSetupVariants)); ++idx) {
		const auto item = kSetupVariants[idx];
		const auto label = QStringView(item.label).toString();
		const auto b = Ui::CreateChild<SetupButton>(page1, label);
		const auto col = idx % kVarCols;
		const auto rowIdx = idx / kVarCols;
		const auto x = col * (chipW + chipGap);
		const auto bw = (col == kVarCols - 1) ? (w - x) : chipW;
		b->setGeometry(x, variantGridTop + rowIdx * (chipH + chipGap), bw, chipH);
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto active = (state->variant == item.id);
			p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHigh);
			p.drawRoundedRect(rect, chipH / 2.0, chipH / 2.0);
			if (active) {
				p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
				p.setBrush(Qt::NoBrush);
				p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), chipH / 2.0, chipH / 2.0);
			}
			auto f = st::semiboldFont->f;
			f.setPixelSize(std::max(style::ConvertScale(11), 1));
			p.setFont(f);
			p.setPen(active ? c.onSecondaryContainer : c.onSurface);
			p.drawText(rect.adjusted(style::ConvertScale(3), 0, -style::ConvertScale(3), 0),
				Qt::AlignCenter, label);
		};
		b->setClickedCallback([=] {
			state->variant = item.id;
			state->applyAppearanceLive();
			refresh();
		});
	}

	// All 12 Accent Colors (6x2 grid matching main settings, zero duplicates)
	constexpr auto kColorCols = 6;
	const auto colorCellW = w / kColorCols;
	const auto circleD = style::ConvertScale(28);
	for (auto idx = 0; idx != int(std::size(kSetupAccentSwatches)); ++idx) {
		const auto sw = kSetupAccentSwatches[idx];
		const auto label = Tr(sw.ru, sw.en);
		const auto seed = QColor::fromRgba(sw.argb);
		const auto b = Ui::CreateChild<SetupButton>(page1, label);
		b->hoverRadius = double(style::ConvertScale(10));
		const auto col = idx % kColorCols;
		const auto rowIdx = idx / kColorCols;
		b->setGeometry(col * colorCellW, colorGridTop + rowIdx * colorCellH, colorCellW, colorCellH);
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto selected = (state->seed.rgb() == seed.rgb());
			const auto cx = rect.width() / 2.0;
			const auto cy = style::ConvertScale(17);
			const auto r = circleD / 2.0;
			if (selected) {
				p.setPen(QPen(c.onSurface, style::ConvertScale(2)));
				p.setBrush(Qt::NoBrush);
				p.drawEllipse(QPointF(cx, cy), r + style::ConvertScale(2.5), r + style::ConvertScale(2.5));
			}
			p.setPen(Qt::NoPen);
			p.setBrush(seed);
			p.drawEllipse(QPointF(cx, cy), r, r);

			auto f = selected ? st::semiboldFont->f : st::normalFont->f;
			f.setPixelSize(std::max(style::ConvertScale(9), 1));
			p.setFont(f);
			p.setPen(selected ? c.onSurface : c.onSurfaceVariant);
			p.drawText(
				QRect(0, style::ConvertScale(32), rect.width(), style::ConvertScale(24)),
				Qt::AlignHCenter | Qt::AlignTop,
				label);
		};
		b->setClickedCallback([=] {
			state->seed = seed;
			state->applyAppearanceLive();
			refresh();
		});
	}

	// Chat background selector (4x2 chips)
	constexpr auto kBgCols = 4;
	const auto bgChipW = (w - chipGap * (kBgCols - 1)) / kBgCols;
	for (auto idx = 0; idx != int(std::size(kSetupChatBgs)); ++idx) {
		const auto item = kSetupChatBgs[idx];
		const auto label = Tr(item.ru, item.en);
		const auto b = Ui::CreateChild<SetupButton>(page1, label);
		const auto col = idx % kBgCols;
		const auto rowIdx = idx / kBgCols;
		const auto x = col * (bgChipW + chipGap);
		const auto bw = (col == kBgCols - 1) ? (w - x) : bgChipW;
		b->setGeometry(x, bgGridTop + rowIdx * (chipH + chipGap), bw, chipH);
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto active = (state->chatBgMode == item.mode);
			p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHigh);
			p.drawRoundedRect(rect, chipH / 2.0, chipH / 2.0);
			if (active) {
				p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
				p.setBrush(Qt::NoBrush);
				p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), chipH / 2.0, chipH / 2.0);
			}
			auto f = st::semiboldFont->f;
			f.setPixelSize(std::max(style::ConvertScale(11), 1));
			p.setFont(f);
			p.setPen(active ? c.onSecondaryContainer : c.onSurface);
			p.drawText(rect.adjusted(style::ConvertScale(3), 0, -style::ConvertScale(3), 0),
				Qt::AlignCenter, label);
		};
		b->setClickedCallback([=] {
			state->chatBgMode = item.mode;
			PixelGram::CurrentConfig().chatBgMode = item.mode;
			PixelGram::SaveConfig();
			for (const auto top : QApplication::allWidgets()) {
				top->update();
			}
			refresh();
		});
	}

	// Snowflakes toggle card
	{
		const auto label = Tr(u"Снежинки в чатах"_q, u"Snowfall in chats"_q);
		const auto b = Ui::CreateChild<SetupButton>(page1, label);
		b->setGeometry(0, snowTop, w, snowH);
		b->hoverRadius = double(style::ConvertScale(14));
		const auto toggle = b->lifetime().make_state<Ui::ToggleView>(
			st::defaultToggle, state->snowInChat, [=] { b->update(); });
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto locked = PixelGram::LiteMode();
			const auto size = toggle->getSize();
			const auto right = w - 2 * gap - size.width();
			p.setBrush(c.surfaceContainerHigh);
			p.drawRoundedRect(rect, style::ConvertScale(14), style::ConvertScale(14));
			if (locked) p.setOpacity(.55);
			p.setPen(c.onSurface);
			p.setFont(st::pgSetupLabel);
			p.drawText(QRect(2 * gap, 0, right - 3 * gap, snowH),
				Qt::AlignLeft | Qt::AlignVCenter,
				locked ? Tr(u"Снежинки (откл. в режиме слабых ПК)"_q, u"Snowfall (paused in Potato Mode)"_q) : label);
			toggle->paint(p, right, (snowH - size.height()) / 2, w);
		};
		b->setClickedCallback([=] {
			if (PixelGram::LiteMode()) return;
			state->snowInChat = !state->snowInChat;
			PixelGram::CurrentConfig().snowInChat = state->snowInChat;
			PixelGram::SaveConfig();
			toggle->setChecked(state->snowInChat, anim::type::normal);
			for (const auto top : QApplication::allWidgets()) {
				top->update();
			}
			refresh();
		});
	}

	// --- STEP 2: Profile (Banner, Quick Banner Presets, Badge + Style, Avatar Shape) ---
	{
		const auto bannerSummary = [] {
			const auto &cfg = PixelGram::CurrentConfig();
			if (cfg.profileBannerType == u"solid"_q) return Tr(u"Однотонный"_q, u"Solid"_q);
			if (cfg.profileBannerType == u"pattern"_q) return Tr(u"Узор"_q, u"Pattern"_q);
			if (cfg.profileBannerType == u"image"_q) return Tr(u"Картинка"_q, u"Image"_q);
			if (cfg.profileBannerType == u"gif"_q) return u"GIF"_q;
			if (cfg.profileBannerType == u"mp4"_q) return u"MP4"_q;
			return Tr(u"Не задан"_q, u"None"_q);
		};
		const auto bannerCard = Ui::CreateChild<SetupButton>(page2, Tr(u"Баннер профиля"_q, u"Profile banner"_q));
		bannerCard->setGeometry(0, 0, w, bannerRowH);
		bannerCard->hoverRadius = double(style::ConvertScale(15));
		bannerCard->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			p.setBrush(c.surfaceContainerHigh);
			p.drawRoundedRect(rect, style::ConvertScale(15), style::ConvertScale(15));
			p.setPen(c.onSurface);
			p.setFont(st::pgSetupLabel);
			p.drawText(QRect(2 * gap, style::ConvertScale(6), w - style::ConvertScale(130), style::ConvertScale(20)),
				Qt::AlignLeft | Qt::AlignVCenter, Tr(u"Баннер профиля"_q, u"Profile banner"_q));
			p.setFont(st::pgSetupSmall);
			p.setPen(c.onSurfaceVariant);
			p.drawText(QRect(2 * gap, style::ConvertScale(26), w - style::ConvertScale(130), style::ConvertScale(18)),
				Qt::AlignLeft | Qt::AlignVCenter,
				Tr(u"Текущий: %1"_q, u"Current: %1"_q).arg(bannerSummary()));

			const auto pillW = style::ConvertScale(96);
			const auto pillH = style::ConvertScale(28);
			const auto pillRect = QRect(w - pillW - style::ConvertScale(12), (bannerRowH - pillH) / 2, pillW, pillH);
			p.setPen(Qt::NoPen);
			p.setBrush(c.primaryContainer);
			p.drawRoundedRect(pillRect, pillH / 2.0, pillH / 2.0);
			auto pf = st::semiboldFont->f;
			pf.setPixelSize(std::max(style::ConvertScale(11), 1));
			p.setFont(pf);
			p.setPen(c.onPrimaryContainer);
			p.drawText(pillRect, Qt::AlignCenter, Tr(u"Редактор ›"_q, u"Customize ›"_q));
		};
		bannerCard->setClickedCallback([=] {
			if (const auto sc = controller->sessionController()) {
				PixelGram::ShowProfileBannerBox(sc, sc->session().userId().bare, [=] {
					refresh();
				});
			}
		});

		// 5 Quick banner preset chips
		constexpr auto kPreCount = int(std::size(kSetupBannerPresets));
		const auto preW = (w - chipGap * (kPreCount - 1)) / kPreCount;
		for (auto i = 0; i != kPreCount; ++i) {
			const auto item = kSetupBannerPresets[i];
			const auto label = Tr(item.ru, item.en);
			const auto b = Ui::CreateChild<SetupButton>(page2, label);
			const auto x = i * (preW + chipGap);
			const auto bw = (i == kPreCount - 1) ? (w - x) : preW;
			b->setGeometry(x, presetTop, bw, chipH);
			b->draw = [=](QPainter &p, QRect rect, bool, bool) {
				const auto &c = state->colors;
				const auto &cfg = PixelGram::CurrentConfig();
				const auto typeStr = QStringView(item.type).toString();
				const auto patStr = QStringView(item.pattern).toString();
				const auto active = (cfg.profileBannerType == typeStr)
					&& (typeStr != u"pattern"_q || cfg.profileBannerPattern == patStr);
				p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHigh);
				p.drawRoundedRect(rect, chipH / 2.0, chipH / 2.0);
				if (active) {
					p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
					p.setBrush(Qt::NoBrush);
					p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), chipH / 2.0, chipH / 2.0);
				}
				auto f = st::semiboldFont->f;
				f.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(f);
				p.setPen(active ? c.onSecondaryContainer : c.onSurface);
				p.drawText(rect, Qt::AlignCenter, label);
			};
			b->setClickedCallback([=] {
				auto &cfg = PixelGram::CurrentConfig();
				cfg.profileBannerType = QStringView(item.type).toString();
				cfg.profileBannerPattern = QStringView(item.pattern).toString();
				if (cfg.profileBannerType != u"none"_q) {
					cfg.profileBannerColor = state->colors.primaryContainer.rgba();
					cfg.profileBannerColor2 = state->colors.surfaceContainerLowest.rgba();
				}
				PixelGram::SaveConfig();
				syncCloudIfLoggedIn();
				refresh();
			});
		}

		// PixelGram Badge toggle
		const auto badgeCard = Ui::CreateChild<SetupButton>(page2, Tr(u"Значок PixelGram"_q, u"PixelGram badge"_q));
		badgeCard->setGeometry(0, badgeRowTop, w, bannerRowH);
		badgeCard->hoverRadius = double(style::ConvertScale(15));
		const auto badgeToggle = badgeCard->lifetime().make_state<Ui::ToggleView>(
			st::defaultToggle, PixelGram::CurrentConfig().pixelgramBadgeEnabled, [=] { badgeCard->update(); });
		badgeCard->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			const auto size = badgeToggle->getSize();
			const auto right = w - 2 * gap - size.width();
			p.setBrush(c.surfaceContainerHigh);
			p.drawRoundedRect(rect, style::ConvertScale(15), style::ConvertScale(15));
			p.setPen(c.onSurface);
			p.setFont(st::pgSetupLabel);
			p.drawText(QRect(2 * gap, style::ConvertScale(6), right - 3 * gap, style::ConvertScale(20)),
				Qt::AlignLeft | Qt::AlignVCenter, Tr(u"Значок PixelGram рядом с ником"_q, u"PixelGram badge next to name"_q));
			p.setFont(st::pgSetupSmall);
			p.setPen(c.onSurfaceVariant);
			p.drawText(QRect(2 * gap, style::ConvertScale(26), right - 3 * gap, style::ConvertScale(18)),
				Qt::AlignLeft | Qt::AlignVCenter, Tr(u"Виден другим пользователям PixelGram"_q, u"Visible to other PixelGram users"_q));
			badgeToggle->paint(p, right, (bannerRowH - size.height()) / 2, w);
		};
		badgeCard->setClickedCallback([=] {
			auto &cfg = PixelGram::CurrentConfig();
			cfg.pixelgramBadgeEnabled = !cfg.pixelgramBadgeEnabled;
			PixelGram::SaveConfig();
			syncCloudIfLoggedIn();
			badgeToggle->setChecked(cfg.pixelgramBadgeEnabled, anim::type::normal);
			refresh();
		});

		// Badge style chips
		struct BadgeStyleOpt { QString id; QString label; };
		std::vector<BadgeStyleOpt> badgeStyles = {
			{ u"cherry"_q, Tr(u"Вишня"_q, u"Cherry"_q) },
			{ u"accent"_q, Tr(u"Акцент"_q, u"Accent"_q) },
			{ u"mono"_q, Tr(u"Моно"_q, u"Mono"_q) },
		};
		if (allowDonor) {
			badgeStyles.push_back({ u"donor"_q, u"Supporter"_q });
		}
		if (allowDev) {
			badgeStyles.push_back({ u"dev"_q, u"Developer"_q });
		}
		const auto bsCount = int(badgeStyles.size());
		const auto bsW = (w - chipGap * (bsCount - 1)) / bsCount;
		for (auto i = 0; i != bsCount; ++i) {
			const auto opt = badgeStyles[i];
			const auto b = Ui::CreateChild<SetupButton>(page2, opt.label);
			const auto x = i * (bsW + chipGap);
			const auto bw = (i == bsCount - 1) ? (w - x) : bsW;
			b->setGeometry(x, badgeStyleTop, bw, chipH);
			b->draw = [=](QPainter &p, QRect rect, bool, bool) {
				const auto &c = state->colors;
				const auto &cfg = PixelGram::CurrentConfig();
				const auto active = cfg.pixelgramBadgeEnabled && (cfg.pixelgramBadgeStyle == opt.id);
				if (!cfg.pixelgramBadgeEnabled) p.setOpacity(0.45);
				p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHigh);
				p.drawRoundedRect(rect, chipH / 2.0, chipH / 2.0);
				if (active) {
					p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
					p.setBrush(Qt::NoBrush);
					p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), chipH / 2.0, chipH / 2.0);
				}
				auto f = st::semiboldFont->f;
				f.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(f);
				p.setPen(active ? c.onSecondaryContainer : c.onSurface);
				p.drawText(rect, Qt::AlignCenter, opt.label);
			};
			b->setClickedCallback([=] {
				auto &cfg = PixelGram::CurrentConfig();
				cfg.pixelgramBadgeEnabled = true;
				cfg.pixelgramBadgeStyle = opt.id;
				PixelGram::SaveConfig();
				syncCloudIfLoggedIn();
				badgeToggle->setChecked(true, anim::type::normal);
				refresh();
			});
		}

		// Avatar shape chips (6 in 1 clean row)
		constexpr auto kShapeCount = int(std::size(kSetupAvatarShapes));
		const auto shW = (w - chipGap * (kShapeCount - 1)) / kShapeCount;
		for (auto i = 0; i != kShapeCount; ++i) {
			const auto item = kSetupAvatarShapes[i];
			const auto label = Tr(item.ru, item.en);
			const auto b = Ui::CreateChild<SetupButton>(page2, label);
			const auto x = i * (shW + chipGap);
			const auto bw = (i == kShapeCount - 1) ? (w - x) : shW;
			b->setGeometry(x, avatarGridTop, bw, chipH);
			b->draw = [=](QPainter &p, QRect rect, bool, bool) {
				const auto &c = state->colors;
				const auto active = (PixelGram::CurrentConfig().avatarShape == item.shape);
				p.setBrush(active ? c.secondaryContainer : c.surfaceContainerHigh);
				p.drawRoundedRect(rect, chipH / 2.0, chipH / 2.0);
				if (active) {
					p.setPen(QPen(c.primary, style::ConvertScale(1.5)));
					p.setBrush(Qt::NoBrush);
					p.drawRoundedRect(rect.adjusted(1, 1, -1, -1), chipH / 2.0, chipH / 2.0);
				}
				auto f = st::semiboldFont->f;
				f.setPixelSize(std::max(style::ConvertScale(10), 1));
				p.setFont(f);
				p.setPen(active ? c.onSecondaryContainer : c.onSurface);
				p.drawText(rect, Qt::AlignCenter, label);
			};
			b->setClickedCallback([=] {
				auto &cfg = PixelGram::CurrentConfig();
				cfg.avatarShape = item.shape;
				PixelGram::IncrementAvatarShapeVersion();
				PixelGram::SaveConfig();
				for (const auto top : QApplication::allWidgets()) {
					top->update();
				}
				refresh();
			});
		}
	}

	// --- STEP 3: Finale circular arrow button + top-left subtle back button ---
	{
		const auto finaleBack = Ui::CreateChild<SetupButton>(page3, Tr(u"Назад"_q, u"Back"_q));
		const auto bkSz = style::ConvertScale(34);
		finaleBack->setGeometry(pad, pad - style::ConvertScale(5), bkSz, bkSz);
		finaleBack->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			p.setBrush(c.surfaceContainerHigh);
			p.drawEllipse(rect);
			p.setPen(QPen(c.onSurface, style::ConvertScale(2.0), Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
			const auto cx = rect.width() / 2.0;
			const auto cy = rect.height() / 2.0;
			const auto d = style::ConvertScale(5);
			p.drawLine(QPointF(cx + d, cy), QPointF(cx - d, cy));
			p.drawLine(QPointF(cx - d, cy), QPointF(cx, cy - d));
			p.drawLine(QPointF(cx - d, cy), QPointF(cx, cy + d));
		};
		finaleBack->setClickedCallback([=] {
			state->step = 2;
			refresh();
		});

		const auto startBtn = Ui::CreateChild<SetupButton>(page3, Tr(u"Начать пользоваться"_q, u"Start using PixelGram"_q));
		const auto fabOuter = style::ConvertScale(88);
		const auto fabSize = style::ConvertScale(66);
		startBtn->setGeometry((modalW - fabOuter) / 2, style::ConvertScale(266), fabOuter, fabOuter);
		startBtn->customHover = true;
		startBtn->draw = [=](QPainter &p, QRect rect, bool over, bool down) {
			const auto &c = state->colors;
			const auto cx = rect.width() / 2.0;
			const auto cy = rect.height() / 2.0;
			const auto haloR = (over ? fabOuter : (fabSize + style::ConvertScale(14))) / 2.0;
			auto halo = c.primary;
			halo.setAlpha(down ? 85 : over ? 62 : 34);
			p.setPen(Qt::NoPen);
			p.setBrush(halo);
			p.drawEllipse(QPointF(cx, cy), haloR, haloR);

			const auto r = (down ? (fabSize - style::ConvertScale(3)) : fabSize) / 2.0;
			p.setBrush(c.primary);
			p.drawEllipse(QPointF(cx, cy), r, r);

			// Bold inviting right arrow ->
			p.setPen(QPen(c.onPrimary, style::ConvertScale(2.8), Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
			const auto arrowHalf = style::ConvertScale(9);
			const auto head = style::ConvertScale(7);
			const auto shiftX = over ? style::ConvertScale(2) : 0;
			p.drawLine(QPointF(cx - arrowHalf + shiftX, cy), QPointF(cx + arrowHalf + shiftX, cy));
			p.drawLine(QPointF(cx + arrowHalf - head + shiftX, cy - head), QPointF(cx + arrowHalf + shiftX, cy));
			p.drawLine(QPointF(cx + arrowHalf - head + shiftX, cy + head), QPointF(cx + arrowHalf + shiftX, cy));
		};
		startBtn->setClickedCallback([=] {
			const auto chosen = *state;
			box->closeBox();
			chosen.applyAllAndSave();
		});
	}

	for (const auto b : { back, next }) {
		b->draw = [=](QPainter &p, QRect rect, bool, bool) {
			const auto &c = state->colors;
			p.setBrush(b == next ? c.primary : c.surfaceContainerHigh);
			p.drawRoundedRect(rect, actionH / 2.0, actionH / 2.0);
			p.setFont(st::pgSetupLabel);
			p.setPen(b == next ? c.onPrimary : c.onSurface);
			p.drawText(rect, Qt::AlignCenter, b->accessibleName());
		};
	}
	back->setClickedCallback([=] {
		if (state->step > 0) {
			state->step--;
			refresh();
		} else {
			PixelGram::FinishInitialSetup();
			box->closeBox();
		}
	});
	next->setClickedCallback([=] {
		if (state->step < 3) {
			state->step++;
			refresh();
		}
	});
	refresh();
}

} // namespace

void ShowPixelGramSetup(not_null<Window::Controller*> controller) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		SetupContent(box, controller);
	}));
}

namespace details {

StartWidget::StartWidget(
	QWidget *parent,
	not_null<Main::Account*> account,
	not_null<Data*> data)
: Step(parent, account, data, true) {
	setMouseTracking(true);
	setTitleText(rpl::single(u"PixelGram Desktop"_q));
	setDescriptionText(tr::lng_intro_about());
	show();
}

void StartWidget::submit() {
	account().destroyStaleAuthorizationKeys();
	goNext<QrWidget>();
}

rpl::producer<QString> StartWidget::nextButtonText() const {
	return tr::lng_start_msgs();
}

rpl::producer<> StartWidget::nextButtonFocusRequests() const {
	return _nextButtonFocusRequests.events();
}

void StartWidget::activate() {
	Step::activate();
	setInnerFocus();
}

void StartWidget::setInnerFocus() {
	_nextButtonFocusRequests.fire({});
}

} // namespace details
} // namespace Intro
