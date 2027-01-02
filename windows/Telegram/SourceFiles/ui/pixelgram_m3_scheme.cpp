#include "ui/pixelgram_m3_scheme.h"
#include "settings/pixelgram_settings.h"
#include "settings/pixelgram_performance.h"
#include "ui/style/style_core_palette.h"
#include "ui/style/style_core_icon.h"
#include "ui/style/style_core.h"
#include "ui/ui_utility.h"

#include "cpp/cam/hct.h"
#include "cpp/scheme/scheme_tonal_spot.h"
#include "cpp/scheme/scheme_expressive.h"
#include "cpp/scheme/scheme_fruit_salad.h"
#include "cpp/scheme/scheme_vibrant.h"
#include "cpp/scheme/scheme_neutral.h"
#include "cpp/scheme/scheme_monochrome.h"
#include "cpp/scheme/scheme_rainbow.h"
#include "cpp/scheme/scheme_fidelity.h"
#include "cpp/scheme/scheme_content.h"
#include "cpp/dynamiccolor/material_dynamic_colors.h"

#include "core/application.h"
#include "core/core_settings.h"
#include "window/themes/window_theme.h"
#include "styles/palette.h"

namespace Ui {
void SetMaterialSettingsCards(bool enabled);
void SetMaterialSideBarPill(bool enabled);
} // namespace Ui

#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QElapsedTimer>
#include <QtCore/QPointer>
#include <QtCore/QTimer>
#include <QtGui/QImageReader>
#include <QtGui/QLinearGradient>
#include <QtGui/QPainter>
#include <QtGui/QPainterPath>
#include <QtGui/QPixmap>
#include <QtGui/QPixmapCache>
#include <QtGui/QScreen>
#include <QtWidgets/QApplication>
#include <QtWidgets/QWidget>
#include <cmath>

namespace PixelGram {

inline QColor ArgbToQColor(material_color_utilities::Argb argb) {
	return QColor(
		(argb >> 16) & 0xFF,
		(argb >> 8) & 0xFF,
		argb & 0xFF,
		(argb >> 24) & 0xFF);
}

inline material_color_utilities::Argb QColorToArgb(const QColor &c) {
	return ((c.alpha() & 0xFF) << 24)
		| ((c.red() & 0xFF) << 16)
		| ((c.green() & 0xFF) << 8)
		| (c.blue() & 0xFF);
}

M3SchemeRoles GenerateM3SchemeFromSeed(
		const QColor &seed,
		bool isDark,
		int variant,
		double contrast) {
	using namespace material_color_utilities;

	const auto argb = QColorToArgb(seed);
	Hct sourceHct(argb);

	if (variant == 9) { // OLED (AMOLED)
		M3SchemeRoles roles;
		const bool isAchromatic = (sourceHct.get_chroma() < 8.0);

		if (isDark) {
			roles.surface = QColor(0, 0, 0);
			roles.surfaceDim = QColor(0, 0, 0);
			roles.surfaceBright = QColor(0x18, 0x18, 0x18);
			roles.surfaceContainerLowest = QColor(0, 0, 0);
			roles.surfaceContainerLow = QColor(0x08, 0x08, 0x08);
			roles.surfaceContainer = QColor(0x10, 0x10, 0x10);
			roles.surfaceContainerHigh = QColor(0x18, 0x18, 0x18);
			roles.surfaceContainerHighest = QColor(0x22, 0x22, 0x22);
			roles.outline = QColor(0x38, 0x38, 0x38);
			roles.outlineVariant = QColor(0x22, 0x22, 0x22);
			roles.shadow = QColor(0, 0, 0);
			roles.scrim = QColor(0, 0, 0);
			roles.inverseSurface = QColor(255, 255, 255);
			roles.inverseOnSurface = QColor(0, 0, 0);

			roles.onSurface = QColor(255, 255, 255);
			roles.onSurfaceVariant = QColor(0xC4, 0xC4, 0xC4);
			roles.fixedWhite = QColor(255, 255, 255);
			roles.fixedBlack = QColor(0, 0, 0);

			roles.error = QColor(0xFF, 0x54, 0x49);
			roles.onError = QColor(0x69, 0x00, 0x05);
			roles.errorContainer = QColor(0x93, 0x00, 0x0A);
			roles.onErrorContainer = QColor(0xFF, 0xDA, 0xD6);

			if (isAchromatic) {
				roles.primary = QColor(255, 255, 255);
				roles.onPrimary = QColor(0, 0, 0);
				roles.primaryContainer = QColor(0x24, 0x24, 0x24);
				roles.onPrimaryContainer = QColor(255, 255, 255);
				roles.secondary = QColor(0xE0, 0xE0, 0xE0);
				roles.onSecondary = QColor(0, 0, 0);
				roles.secondaryContainer = QColor(0x1C, 0x1C, 0x1C);
				roles.onSecondaryContainer = QColor(255, 255, 255);
				roles.tertiary = QColor(0xC0, 0xC0, 0xC0);
				roles.onTertiary = QColor(0, 0, 0);
				roles.tertiaryContainer = QColor(0x16, 0x16, 0x16);
				roles.onTertiaryContainer = QColor(255, 255, 255);
				roles.inversePrimary = QColor(0, 0, 0);
			} else {
				SchemeVibrant baseScheme(sourceHct, true, contrast);
				roles.primary = ArgbToQColor(MaterialDynamicColors::Primary().GetArgb(baseScheme));
				roles.onPrimary = ArgbToQColor(MaterialDynamicColors::OnPrimary().GetArgb(baseScheme));
				roles.primaryContainer = ArgbToQColor(MaterialDynamicColors::PrimaryContainer().GetArgb(baseScheme));
				roles.onPrimaryContainer = ArgbToQColor(MaterialDynamicColors::OnPrimaryContainer().GetArgb(baseScheme));
				roles.secondary = ArgbToQColor(MaterialDynamicColors::Secondary().GetArgb(baseScheme));
				roles.onSecondary = ArgbToQColor(MaterialDynamicColors::OnSecondary().GetArgb(baseScheme));
				roles.secondaryContainer = ArgbToQColor(MaterialDynamicColors::SecondaryContainer().GetArgb(baseScheme));
				roles.onSecondaryContainer = ArgbToQColor(MaterialDynamicColors::OnSecondaryContainer().GetArgb(baseScheme));
				roles.tertiary = ArgbToQColor(MaterialDynamicColors::Tertiary().GetArgb(baseScheme));
				roles.onTertiary = ArgbToQColor(MaterialDynamicColors::OnTertiary().GetArgb(baseScheme));
				roles.tertiaryContainer = ArgbToQColor(MaterialDynamicColors::TertiaryContainer().GetArgb(baseScheme));
				roles.onTertiaryContainer = ArgbToQColor(MaterialDynamicColors::OnTertiaryContainer().GetArgb(baseScheme));
				roles.inversePrimary = ArgbToQColor(MaterialDynamicColors::InversePrimary().GetArgb(baseScheme));
			}
		} else {
			roles.surface = QColor(255, 255, 255);
			roles.surfaceDim = QColor(0xF5, 0xF5, 0xF5);
			roles.surfaceBright = QColor(255, 255, 255);
			roles.surfaceContainerLowest = QColor(255, 255, 255);
			roles.surfaceContainerLow = QColor(0xFA, 0xFA, 0xFA);
			roles.surfaceContainer = QColor(0xF0, 0xF0, 0xF0);
			roles.surfaceContainerHigh = QColor(0xE8, 0xE8, 0xE8);
			roles.surfaceContainerHighest = QColor(0xDE, 0xDE, 0xDE);
			roles.outline = QColor(0x60, 0x60, 0x60);
			roles.outlineVariant = QColor(0xD0, 0xD0, 0xD0);
			roles.shadow = QColor(0, 0, 0);
			roles.scrim = QColor(0, 0, 0);
			roles.inverseSurface = QColor(0, 0, 0);
			roles.inverseOnSurface = QColor(255, 255, 255);

			roles.onSurface = QColor(0, 0, 0);
			roles.onSurfaceVariant = QColor(0x38, 0x38, 0x38);
			roles.fixedWhite = QColor(255, 255, 255);
			roles.fixedBlack = QColor(0, 0, 0);

			roles.error = QColor(0xBA, 0x1A, 0x1A);
			roles.onError = QColor(255, 255, 255);
			roles.errorContainer = QColor(0xFF, 0xDA, 0xD6);
			roles.onErrorContainer = QColor(0x41, 0x00, 0x02);

			if (isAchromatic) {
				roles.primary = QColor(0, 0, 0);
				roles.onPrimary = QColor(255, 255, 255);
				roles.primaryContainer = QColor(0xE0, 0xE0, 0xE0);
				roles.onPrimaryContainer = QColor(0, 0, 0);
				roles.secondary = QColor(0x2B, 0x2B, 0x2B);
				roles.onSecondary = QColor(255, 255, 255);
				roles.secondaryContainer = QColor(0xEB, 0xEB, 0xEB);
				roles.onSecondaryContainer = QColor(0, 0, 0);
				roles.tertiary = QColor(0x44, 0x44, 0x44);
				roles.onTertiary = QColor(255, 255, 255);
				roles.tertiaryContainer = QColor(0xF0, 0xF0, 0xF0);
				roles.onTertiaryContainer = QColor(0, 0, 0);
				roles.inversePrimary = QColor(255, 255, 255);
			} else {
				SchemeVibrant baseScheme(sourceHct, false, contrast);
				roles.primary = ArgbToQColor(MaterialDynamicColors::Primary().GetArgb(baseScheme));
				roles.onPrimary = ArgbToQColor(MaterialDynamicColors::OnPrimary().GetArgb(baseScheme));
				roles.primaryContainer = ArgbToQColor(MaterialDynamicColors::PrimaryContainer().GetArgb(baseScheme));
				roles.onPrimaryContainer = ArgbToQColor(MaterialDynamicColors::OnPrimaryContainer().GetArgb(baseScheme));
				roles.secondary = ArgbToQColor(MaterialDynamicColors::Secondary().GetArgb(baseScheme));
				roles.onSecondary = ArgbToQColor(MaterialDynamicColors::OnSecondary().GetArgb(baseScheme));
				roles.secondaryContainer = ArgbToQColor(MaterialDynamicColors::SecondaryContainer().GetArgb(baseScheme));
				roles.onSecondaryContainer = ArgbToQColor(MaterialDynamicColors::OnSecondaryContainer().GetArgb(baseScheme));
				roles.tertiary = ArgbToQColor(MaterialDynamicColors::Tertiary().GetArgb(baseScheme));
				roles.onTertiary = ArgbToQColor(MaterialDynamicColors::OnTertiary().GetArgb(baseScheme));
				roles.tertiaryContainer = ArgbToQColor(MaterialDynamicColors::TertiaryContainer().GetArgb(baseScheme));
				roles.onTertiaryContainer = ArgbToQColor(MaterialDynamicColors::OnTertiaryContainer().GetArgb(baseScheme));
				roles.inversePrimary = ArgbToQColor(MaterialDynamicColors::InversePrimary().GetArgb(baseScheme));
			}
		}
		return roles;
	}

	std::unique_ptr<DynamicScheme> scheme;
	switch (variant) {
	case 1:
		scheme = std::make_unique<SchemeExpressive>(sourceHct, isDark, contrast);
		break;
	case 2:
		scheme = std::make_unique<SchemeFruitSalad>(sourceHct, isDark, contrast);
		break;
	case 3:
		scheme = std::make_unique<SchemeVibrant>(sourceHct, isDark, contrast);
		break;
	case 4:
		scheme = std::make_unique<SchemeNeutral>(sourceHct, isDark, contrast);
		break;
	case 5:
		scheme = std::make_unique<SchemeMonochrome>(sourceHct, isDark, contrast);
		break;
	case 6:
		scheme = std::make_unique<SchemeRainbow>(sourceHct, isDark, contrast);
		break;
	case 7:
		scheme = std::make_unique<SchemeFidelity>(sourceHct, isDark, contrast);
		break;
	case 8:
		scheme = std::make_unique<SchemeContent>(sourceHct, isDark, contrast);
		break;
	case 0:
	default:
		scheme = std::make_unique<SchemeTonalSpot>(sourceHct, isDark, contrast);
		break;
	}

	M3SchemeRoles roles;
	roles.primary = ArgbToQColor(MaterialDynamicColors::Primary().GetArgb(*scheme));
	roles.onPrimary = ArgbToQColor(MaterialDynamicColors::OnPrimary().GetArgb(*scheme));
	roles.primaryContainer = ArgbToQColor(MaterialDynamicColors::PrimaryContainer().GetArgb(*scheme));
	roles.onPrimaryContainer = ArgbToQColor(MaterialDynamicColors::OnPrimaryContainer().GetArgb(*scheme));
	roles.secondary = ArgbToQColor(MaterialDynamicColors::Secondary().GetArgb(*scheme));
	roles.onSecondary = ArgbToQColor(MaterialDynamicColors::OnSecondary().GetArgb(*scheme));
	roles.secondaryContainer = ArgbToQColor(MaterialDynamicColors::SecondaryContainer().GetArgb(*scheme));
	roles.onSecondaryContainer = ArgbToQColor(MaterialDynamicColors::OnSecondaryContainer().GetArgb(*scheme));
	roles.tertiary = ArgbToQColor(MaterialDynamicColors::Tertiary().GetArgb(*scheme));
	roles.onTertiary = ArgbToQColor(MaterialDynamicColors::OnTertiary().GetArgb(*scheme));
	roles.tertiaryContainer = ArgbToQColor(MaterialDynamicColors::TertiaryContainer().GetArgb(*scheme));
	roles.onTertiaryContainer = ArgbToQColor(MaterialDynamicColors::OnTertiaryContainer().GetArgb(*scheme));
	roles.error = ArgbToQColor(MaterialDynamicColors::Error().GetArgb(*scheme));
	roles.onError = ArgbToQColor(MaterialDynamicColors::OnError().GetArgb(*scheme));
	roles.errorContainer = ArgbToQColor(MaterialDynamicColors::ErrorContainer().GetArgb(*scheme));
	roles.onErrorContainer = ArgbToQColor(MaterialDynamicColors::OnErrorContainer().GetArgb(*scheme));
	roles.surface = ArgbToQColor(MaterialDynamicColors::Surface().GetArgb(*scheme));
	roles.surfaceDim = ArgbToQColor(MaterialDynamicColors::SurfaceDim().GetArgb(*scheme));
	roles.surfaceBright = ArgbToQColor(MaterialDynamicColors::SurfaceBright().GetArgb(*scheme));
	roles.surfaceContainerLowest = ArgbToQColor(MaterialDynamicColors::SurfaceContainerLowest().GetArgb(*scheme));
	roles.surfaceContainerLow = ArgbToQColor(MaterialDynamicColors::SurfaceContainerLow().GetArgb(*scheme));
	roles.surfaceContainer = ArgbToQColor(MaterialDynamicColors::SurfaceContainer().GetArgb(*scheme));
	roles.surfaceContainerHigh = ArgbToQColor(MaterialDynamicColors::SurfaceContainerHigh().GetArgb(*scheme));
	roles.surfaceContainerHighest = ArgbToQColor(MaterialDynamicColors::SurfaceContainerHighest().GetArgb(*scheme));
	roles.onSurface = ArgbToQColor(MaterialDynamicColors::OnSurface().GetArgb(*scheme));
	roles.onSurfaceVariant = ArgbToQColor(MaterialDynamicColors::OnSurfaceVariant().GetArgb(*scheme));
	roles.outline = ArgbToQColor(MaterialDynamicColors::Outline().GetArgb(*scheme));
	roles.outlineVariant = ArgbToQColor(MaterialDynamicColors::OutlineVariant().GetArgb(*scheme));
	roles.shadow = ArgbToQColor(MaterialDynamicColors::Shadow().GetArgb(*scheme));
	roles.scrim = ArgbToQColor(MaterialDynamicColors::Scrim().GetArgb(*scheme));
	roles.inverseSurface = ArgbToQColor(MaterialDynamicColors::InverseSurface().GetArgb(*scheme));
	roles.inverseOnSurface = ArgbToQColor(MaterialDynamicColors::InverseOnSurface().GetArgb(*scheme));
	roles.inversePrimary = ArgbToQColor(MaterialDynamicColors::InversePrimary().GetArgb(*scheme));
	roles.fixedWhite = QColor(255, 255, 255);
	roles.fixedBlack = QColor(0, 0, 0);

	return roles;
}

QColor GetM3SeedColor() {
	if (Core::Application::exists()) {
		const auto &settings = Core::App().settings();
		if (settings.systemAccentColorEnabled()) {
			if (const auto sys = Window::Theme::SystemAccentColor()) {
				return *sys;
			}
		}
	}
	const auto &config = CurrentConfig();
	return QColor::fromRgba(config.m3SeedColor);
}

void SetM3SeedColor(const QColor &color) {
	auto &config = CurrentConfig();
	config.m3SeedColor = color.rgba();
	SaveConfig();
}

struct MappingEntry {
	const char *key;
	QColor (M3SchemeRoles::*role);
	uint8 alpha;
};

// Explicit table mapping all 586 palette keys to M3 roles with 0 fallback
static const MappingEntry kMappingTable[] = {
	{ "windowBg", &M3SchemeRoles::surface, 255 },
	{ "windowFg", &M3SchemeRoles::onSurface, 255 },
	{ "windowBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "windowBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "windowFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "windowSubTextFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "windowSubTextFgOver", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "windowBoldFg", &M3SchemeRoles::onSurface, 255 },
	{ "windowBoldFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "windowBgActive", &M3SchemeRoles::primary, 255 },
	{ "windowFgActive", &M3SchemeRoles::onPrimary, 255 },
	{ "windowActiveTextFg", &M3SchemeRoles::primary, 255 },
	{ "windowShadowFg", &M3SchemeRoles::shadow, 100 },
	{ "windowShadowFgFallback", &M3SchemeRoles::outlineVariant, 255 },
	{ "shadowFg", &M3SchemeRoles::outlineVariant, 220 },
	{ "slideFadeOutBg", &M3SchemeRoles::scrim, 60 },
	{ "slideFadeOutShadowFg", &M3SchemeRoles::shadow, 100 },
	{ "imageBg", &M3SchemeRoles::surfaceContainerLowest, 255 },
	{ "imageBgTransparent", &M3SchemeRoles::surfaceContainer, 255 },
	{ "activeButtonBg", &M3SchemeRoles::primary, 255 },
	{ "activeButtonBgOver", &M3SchemeRoles::primary, 255 },
	{ "activeButtonBgRipple", &M3SchemeRoles::onPrimary, 40 },
	{ "activeButtonFg", &M3SchemeRoles::onPrimary, 255 },
	{ "activeButtonFgOver", &M3SchemeRoles::onPrimary, 255 },
	{ "activeButtonSecondaryFg", &M3SchemeRoles::onPrimary, 255 },
	{ "activeButtonSecondaryFgOver", &M3SchemeRoles::onPrimary, 255 },
	{ "activeLineFg", &M3SchemeRoles::primary, 255 },
	{ "activeLineFgError", &M3SchemeRoles::error, 255 },
	{ "lightButtonBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "lightButtonBgOver", &M3SchemeRoles::secondaryContainer, 255 },
	{ "lightButtonBgRipple", &M3SchemeRoles::onSecondaryContainer, 40 },
	{ "lightButtonFg", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "lightButtonFgOver", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "attentionButtonFg", &M3SchemeRoles::onErrorContainer, 255 },
	{ "attentionButtonFgOver", &M3SchemeRoles::onErrorContainer, 255 },
	{ "attentionButtonBgOver", &M3SchemeRoles::errorContainer, 255 },
	{ "attentionButtonBgRipple", &M3SchemeRoles::onErrorContainer, 40 },
	{ "menuBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "menuBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "menuBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "menuIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "menuIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "menuSubmenuArrowFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "menuFgDisabled", &M3SchemeRoles::outline, 255 },
	{ "menuSeparatorFg", &M3SchemeRoles::outlineVariant, 255 },
	{ "scrollBarBg", &M3SchemeRoles::onSurfaceVariant, 83 },
	{ "scrollBarBgOver", &M3SchemeRoles::onSurfaceVariant, 122 },
	{ "scrollBg", &M3SchemeRoles::outlineVariant, 26 },
	{ "scrollBgOver", &M3SchemeRoles::outlineVariant, 44 },
	{ "smallCloseIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "smallCloseIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "radialFg", &M3SchemeRoles::primary, 255 },
	{ "radialBg", &M3SchemeRoles::scrim, 86 },
	{ "placeholderFg", &M3SchemeRoles::outline, 255 },
	{ "placeholderFgActive", &M3SchemeRoles::outline, 255 },
	{ "inputBorderFg", &M3SchemeRoles::outlineVariant, 255 },
	{ "filterInputBorderFg", &M3SchemeRoles::primary, 255 },
	{ "filterInputActiveBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "filterInputInactiveBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "checkboxFg", &M3SchemeRoles::outline, 255 },
	{ "botKbBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "botKbDownBg", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "botKbColor", &M3SchemeRoles::onSurface, 255 },
	{ "botKbPrimaryBg", &M3SchemeRoles::primaryContainer, 204 },
	{ "botKbDangerBg", &M3SchemeRoles::errorContainer, 204 },
	{ "botKbSuccessBg", &M3SchemeRoles::tertiaryContainer, 204 },
	{ "botKbInlinePrimaryBg", &M3SchemeRoles::primaryContainer, 179 },
	{ "botKbInlineDangerBg", &M3SchemeRoles::errorContainer, 179 },
	{ "botKbInlineSuccessBg", &M3SchemeRoles::tertiaryContainer, 179 },
	{ "sliderBgInactive", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "sliderBgActive", &M3SchemeRoles::primary, 255 },
	{ "tooltipBg", &M3SchemeRoles::inverseSurface, 255 },
	{ "tooltipFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "tooltipBorderFg", &M3SchemeRoles::outlineVariant, 255 },
	{ "titleShadow", &M3SchemeRoles::shadow, 3 },
	{ "titleBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleButtonBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleButtonFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "titleButtonBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "titleButtonFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "titleButtonBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleButtonFgActive", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "titleButtonBgActiveOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "titleButtonFgActiveOver", &M3SchemeRoles::onSurface, 255 },
	{ "titleButtonCloseBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleButtonCloseFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "titleButtonCloseBgOver", &M3SchemeRoles::error, 255 },
	{ "titleButtonCloseFgOver", &M3SchemeRoles::onError, 255 },
	{ "titleButtonCloseBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "titleButtonCloseFgActive", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "titleButtonCloseBgActiveOver", &M3SchemeRoles::error, 255 },
	{ "titleButtonCloseFgActiveOver", &M3SchemeRoles::onError, 255 },
	{ "titleFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "titleFgActive", &M3SchemeRoles::onSurface, 255 },
	{ "trayCounterBg", &M3SchemeRoles::error, 255 },
	{ "trayCounterBgMute", &M3SchemeRoles::outline, 255 },
	{ "trayCounterFg", &M3SchemeRoles::onError, 255 },
	{ "trayCounterBgMacInvert", &M3SchemeRoles::onSurface, 255 },
	{ "trayCounterFgMacInvert", &M3SchemeRoles::surface, 1 },
	{ "layerBg", &M3SchemeRoles::scrim, 127 },
	{ "cancelIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "cancelIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "boxBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "boxTextFg", &M3SchemeRoles::onSurface, 255 },
	{ "boxTextFgGood", &M3SchemeRoles::tertiary, 255 },
	{ "boxTextFgError", &M3SchemeRoles::error, 255 },
	{ "boxTitleFg", &M3SchemeRoles::onSurface, 255 },
	{ "boxSearchBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "boxTitleAdditionalFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "boxTitleCloseFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "boxTitleCloseFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "boxDividerBg", &M3SchemeRoles::surface, 0 },
	{ "boxDividerFg", &M3SchemeRoles::surface, 0 },
	{ "paymentsTipActive", &M3SchemeRoles::primary, 255 },
	{ "membersAboutLimitFg", &M3SchemeRoles::error, 255 },
	{ "contactsBg", &M3SchemeRoles::surface, 255 },
	{ "contactsBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "contactsNameFg", &M3SchemeRoles::onSurface, 255 },
	{ "contactsStatusFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "contactsStatusFgOver", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "contactsStatusFgOnline", &M3SchemeRoles::primary, 255 },
	{ "photoCropFadeBg", &M3SchemeRoles::scrim, 127 },
	{ "photoCropPointFg", &M3SchemeRoles::onSurface, 127 },
	{ "callArrowFg", &M3SchemeRoles::primary, 255 },
	{ "callArrowMissedFg", &M3SchemeRoles::error, 255 },
	{ "introBg", &M3SchemeRoles::surface, 255 },
	{ "introTitleFg", &M3SchemeRoles::onSurface, 255 },
	{ "introDescriptionFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "introCoverTopBg", &M3SchemeRoles::primary, 255 },
	{ "introCoverBottomBg", &M3SchemeRoles::primaryContainer, 255 },
	{ "introCoverIconsFg", &M3SchemeRoles::onPrimary, 255 },
	{ "introCoverPlaneTrace", &M3SchemeRoles::onPrimary, 105 },
	{ "introCoverPlaneInner", &M3SchemeRoles::onPrimary, 255 },
	{ "introCoverPlaneOuter", &M3SchemeRoles::onPrimary, 255 },
	{ "introCoverPlaneTop", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsMenuIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsMenuIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "dialogsBg", &M3SchemeRoles::surface, 255 },
	{ "dialogsNameFg", &M3SchemeRoles::onSurface, 255 },
	{ "dialogsChatIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsDateFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsTextFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsTextFgService", &M3SchemeRoles::primary, 255 },
	{ "dialogsDraftFg", &M3SchemeRoles::error, 255 },
	{ "dialogsVerifiedIconBg", &M3SchemeRoles::primary, 255 },
	{ "dialogsVerifiedIconFg", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsSendingIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsSentIconFg", &M3SchemeRoles::primary, 255 },
	{ "dialogsUnreadBg", &M3SchemeRoles::primary, 255 },
	{ "dialogsUnreadBgMuted", &M3SchemeRoles::secondaryContainer, 255 },
	{ "dialogsUnreadFg", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsArchiveFg", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsOnlineBadgeFg", &M3SchemeRoles::primary, 255 },
	{ "dialogsScamFg", &M3SchemeRoles::error, 255 },
	{ "dialogsBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "dialogsNameFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "dialogsChatIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "dialogsDateFgOver", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsTextFgOver", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsTextFgServiceOver", &M3SchemeRoles::primary, 255 },
	{ "dialogsDraftFgOver", &M3SchemeRoles::error, 255 },
	{ "dialogsVerifiedIconBgOver", &M3SchemeRoles::primary, 255 },
	{ "dialogsVerifiedIconFgOver", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsSendingIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "dialogsSentIconFgOver", &M3SchemeRoles::primary, 255 },
	{ "dialogsUnreadBgOver", &M3SchemeRoles::primary, 255 },
	{ "dialogsUnreadBgMutedOver", &M3SchemeRoles::secondaryContainer, 255 },
	{ "dialogsUnreadFgOver", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsArchiveFgOver", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsScamFgOver", &M3SchemeRoles::error, 255 },
	{ "dialogsBgActive", &M3SchemeRoles::secondaryContainer, 255 },
	{ "dialogsNameFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsChatIconFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsDateFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsTextFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsTextFgServiceActive", &M3SchemeRoles::primary, 255 },
	{ "dialogsDraftFgActive", &M3SchemeRoles::error, 255 },
	{ "dialogsVerifiedIconBgActive", &M3SchemeRoles::primary, 255 },
	{ "dialogsVerifiedIconFgActive", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsSendingIconFgActive", &M3SchemeRoles::onSecondaryContainer, 153 },
	{ "dialogsSentIconFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsUnreadBgActive", &M3SchemeRoles::primary, 255 },
	{ "dialogsUnreadBgMutedActive", &M3SchemeRoles::secondaryContainer, 255 },
	{ "dialogsUnreadFgActive", &M3SchemeRoles::onPrimary, 255 },
	{ "dialogsOnlineBadgeFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "dialogsScamFgActive", &M3SchemeRoles::error, 255 },
	{ "dialogsRippleBg", &M3SchemeRoles::onSurface, 30 },
	{ "dialogsRippleBgActive", &M3SchemeRoles::onSecondaryContainer, 30 },
	{ "searchedBarBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "searchedBarFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "searchedTextMatchBg", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "searchedTextMatchFg", &M3SchemeRoles::onTertiaryContainer, 255 },
	{ "searchedTextCurrentMatchBg", &M3SchemeRoles::primary, 255 },
	{ "searchedTextCurrentMatchFg", &M3SchemeRoles::onPrimary, 255 },
	{ "topBarBg", &M3SchemeRoles::surface, 255 },
	{ "emojiPanBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "emojiPanCategories", &M3SchemeRoles::surfaceContainer, 255 },
	{ "emojiPanHeaderFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "emojiPanHeaderBg", &M3SchemeRoles::surfaceContainer, 242 },
	{ "emojiIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "emojiSubIconFgActive", &M3SchemeRoles::primary, 255 },
	{ "stickerPanDeleteBg", &M3SchemeRoles::error, 255 },
	{ "stickerPanDeleteFg", &M3SchemeRoles::onError, 255 },
	{ "stickerPreviewBg", &M3SchemeRoles::scrim, 176 },
	{ "stickerPanPremium1", &M3SchemeRoles::primary, 255 },
	{ "stickerPanPremium2", &M3SchemeRoles::tertiary, 255 },
	{ "historyTextInFg", &M3SchemeRoles::onSurface, 255 },
	{ "historyTextInFgSelected", &M3SchemeRoles::onSurface, 255 },
	{ "historyTextOutFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyTextOutFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyLinkInFg", &M3SchemeRoles::primary, 255 },
	{ "historyLinkInFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyLinkOutFg", &M3SchemeRoles::primary, 255 },
	{ "historyLinkOutFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyFileNameInFg", &M3SchemeRoles::onSurface, 255 },
	{ "historyFileNameInFgSelected", &M3SchemeRoles::onSurface, 255 },
	{ "historyFileNameOutFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyFileNameOutFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyOutIconFg", &M3SchemeRoles::primary, 255 },
	{ "historyOutIconFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyIconFgInverted", &M3SchemeRoles::fixedWhite, 255 },
	{ "historySendingOutIconFg", &M3SchemeRoles::primary, 255 },
	{ "historySendingInIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "historySendingInvertedIconFg", &M3SchemeRoles::fixedWhite, 200 },
	{ "historyCallArrowInFg", &M3SchemeRoles::primary, 255 },
	{ "historyCallArrowInFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyCallArrowMissedInFg", &M3SchemeRoles::error, 255 },
	{ "historyCallArrowMissedInFgSelected", &M3SchemeRoles::error, 255 },
	{ "historyCallArrowOutFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyCallArrowOutFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyUnreadBarBg", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "historyUnreadBarBorder", &M3SchemeRoles::outlineVariant, 24 },
	{ "historyUnreadBarFg", &M3SchemeRoles::primary, 255 },
	{ "historyForwardChooseBg", &M3SchemeRoles::primary, 76 },
	{ "historyForwardChooseFg", &M3SchemeRoles::onPrimary, 255 },
	{ "historyPeer1NameFg", &M3SchemeRoles::primary, 255 },
	{ "historyPeer1NameFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyPeer1UserpicBg", &M3SchemeRoles::primary, 255 },
	{ "historyPeer2NameFg", &M3SchemeRoles::secondary, 255 },
	{ "historyPeer2NameFgSelected", &M3SchemeRoles::secondary, 255 },
	{ "historyPeer2UserpicBg", &M3SchemeRoles::secondary, 255 },
	{ "historyPeer3NameFg", &M3SchemeRoles::tertiary, 255 },
	{ "historyPeer3NameFgSelected", &M3SchemeRoles::tertiary, 255 },
	{ "historyPeer3UserpicBg", &M3SchemeRoles::tertiary, 255 },
	{ "historyPeer4NameFg", &M3SchemeRoles::primaryContainer, 255 },
	{ "historyPeer4NameFgSelected", &M3SchemeRoles::primaryContainer, 255 },
	{ "historyPeer4UserpicBg", &M3SchemeRoles::primaryContainer, 255 },
	{ "historyPeer5NameFg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "historyPeer5NameFgSelected", &M3SchemeRoles::secondaryContainer, 255 },
	{ "historyPeer5UserpicBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "historyPeer6NameFg", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "historyPeer6NameFgSelected", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "historyPeer6UserpicBg", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "historyPeer7NameFg", &M3SchemeRoles::error, 255 },
	{ "historyPeer7NameFgSelected", &M3SchemeRoles::error, 255 },
	{ "historyPeer7UserpicBg", &M3SchemeRoles::error, 255 },
	{ "historyPeer8NameFg", &M3SchemeRoles::outline, 255 },
	{ "historyPeer8NameFgSelected", &M3SchemeRoles::outline, 255 },
	{ "historyPeer8UserpicBg", &M3SchemeRoles::outline, 255 },
	{ "historyPeerUserpicFg", &M3SchemeRoles::onPrimary, 255 },
	{ "historyPeerSavedMessagesBg", &M3SchemeRoles::primary, 255 },
	{ "historyPeerArchiveUserpicBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "historyPeer1UserpicBg2", &M3SchemeRoles::primary, 255 },
	{ "historyPeer2UserpicBg2", &M3SchemeRoles::secondary, 255 },
	{ "historyPeer3UserpicBg2", &M3SchemeRoles::tertiary, 255 },
	{ "historyPeer4UserpicBg2", &M3SchemeRoles::primaryContainer, 255 },
	{ "historyPeer5UserpicBg2", &M3SchemeRoles::secondaryContainer, 255 },
	{ "historyPeer6UserpicBg2", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "historyPeer7UserpicBg2", &M3SchemeRoles::error, 255 },
	{ "historyPeer8UserpicBg2", &M3SchemeRoles::outline, 255 },
	{ "historyPeerSavedMessagesBg2", &M3SchemeRoles::primary, 255 },
	{ "settingsIconBg1", &M3SchemeRoles::error, 255 },
	{ "settingsIconBg2", &M3SchemeRoles::secondary, 255 },
	{ "settingsIconBg3", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "settingsIconBg4", &M3SchemeRoles::primary, 255 },
	{ "settingsIconBg5", &M3SchemeRoles::primaryContainer, 255 },
	{ "settingsIconBg6", &M3SchemeRoles::secondaryContainer, 255 },
	{ "settingsIconBg8", &M3SchemeRoles::outline, 255 },
	{ "settingsIconBgArchive", &M3SchemeRoles::secondaryContainer, 255 },
	{ "settingsIconFg", &M3SchemeRoles::onPrimary, 255 },
	{ "historyScrollBarBg", &M3SchemeRoles::onSurfaceVariant, 122 },
	{ "historyScrollBarBgOver", &M3SchemeRoles::onSurfaceVariant, 188 },
	{ "historyScrollBg", &M3SchemeRoles::outlineVariant, 76 },
	{ "historyScrollBgOver", &M3SchemeRoles::outlineVariant, 107 },
	{ "msgInBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "msgInBgSelected", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "msgOutBg", &M3SchemeRoles::primaryContainer, 255 },
	{ "msgOutBgSelected", &M3SchemeRoles::primaryContainer, 255 },
	{ "msgSelectOverlay", &M3SchemeRoles::primary, 76 },
	{ "msgStickerOverlay", &M3SchemeRoles::scrim, 127 },
	{ "msgInServiceFg", &M3SchemeRoles::primary, 255 },
	{ "msgInServiceFgSelected", &M3SchemeRoles::primary, 255 },
	{ "msgOutServiceFg", &M3SchemeRoles::primary, 255 },
	{ "msgOutServiceFgSelected", &M3SchemeRoles::primary, 255 },
	{ "msgInShadow", &M3SchemeRoles::shadow, 41 },
	{ "msgInShadowSelected", &M3SchemeRoles::shadow, 41 },
	{ "msgOutShadow", &M3SchemeRoles::shadow, 29 },
	{ "msgOutShadowSelected", &M3SchemeRoles::shadow, 34 },
	{ "msgInDateFg", &M3SchemeRoles::onSurfaceVariant, 180 },
	{ "msgInDateFgSelected", &M3SchemeRoles::onSurfaceVariant, 180 },
	{ "msgOutDateFg", &M3SchemeRoles::onPrimaryContainer, 180 },
	{ "msgOutDateFgSelected", &M3SchemeRoles::onPrimaryContainer, 180 },
	{ "msgServiceFg", &M3SchemeRoles::onSurface, 255 },
	{ "msgServiceBg", &M3SchemeRoles::surfaceContainer, 127 },
	{ "msgServiceBgSelected", &M3SchemeRoles::surfaceContainerHigh, 162 },
	{ "msgInReplyBarColor", &M3SchemeRoles::primary, 255 },
	{ "msgInReplyBarSelColor", &M3SchemeRoles::primary, 255 },
	{ "msgOutReplyBarColor", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgOutReplyBarSelColor", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgImgReplyBarColor", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "msgInMonoFg", &M3SchemeRoles::onSurface, 255 },
	{ "msgOutMonoFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgInMonoFgSelected", &M3SchemeRoles::onSurface, 255 },
	{ "msgOutMonoFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgDateImgFg", &M3SchemeRoles::fixedWhite, 255 },
	{ "msgDateImgBg", &M3SchemeRoles::scrim, 140 },
	{ "msgDateImgBgOver", &M3SchemeRoles::scrim, 180 },
	{ "msgDateImgBgSelected", &M3SchemeRoles::scrim, 190 },
	{ "msgFileThumbLinkInFg", &M3SchemeRoles::primary, 255 },
	{ "msgFileThumbLinkInFgSelected", &M3SchemeRoles::primary, 255 },
	{ "msgFileThumbLinkOutFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgFileThumbLinkOutFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgFileInBg", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "msgFileInBgOver", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "msgFileInBgSelected", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "msgFileOutBg", &M3SchemeRoles::primary, 255 },
	{ "msgFileOutBgSelected", &M3SchemeRoles::primary, 255 },
	{ "msgFile1Bg", &M3SchemeRoles::primary, 255 },
	{ "msgFile1BgDark", &M3SchemeRoles::primary, 255 },
	{ "msgFile1BgOver", &M3SchemeRoles::primary, 255 },
	{ "msgFile1BgSelected", &M3SchemeRoles::primary, 255 },
	{ "msgFile2Bg", &M3SchemeRoles::secondary, 255 },
	{ "msgFile2BgDark", &M3SchemeRoles::secondary, 255 },
	{ "msgFile2BgOver", &M3SchemeRoles::secondary, 255 },
	{ "msgFile2BgSelected", &M3SchemeRoles::secondary, 255 },
	{ "msgFile3Bg", &M3SchemeRoles::tertiary, 255 },
	{ "msgFile3BgDark", &M3SchemeRoles::tertiary, 255 },
	{ "msgFile3BgOver", &M3SchemeRoles::tertiary, 255 },
	{ "msgFile3BgSelected", &M3SchemeRoles::tertiary, 255 },
	{ "msgFile4Bg", &M3SchemeRoles::error, 255 },
	{ "msgFile4BgDark", &M3SchemeRoles::error, 255 },
	{ "msgFile4BgOver", &M3SchemeRoles::error, 255 },
	{ "msgFile4BgSelected", &M3SchemeRoles::error, 255 },
	{ "historyFileInIconFg", &M3SchemeRoles::onSurface, 255 },
	{ "historyFileInIconFgSelected", &M3SchemeRoles::onSurface, 255 },
	{ "historyFileInRadialFg", &M3SchemeRoles::primary, 255 },
	{ "historyFileInRadialFgSelected", &M3SchemeRoles::primary, 255 },
	{ "historyFileOutIconFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyFileOutIconFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyFileOutRadialFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyFileOutRadialFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "historyFileThumbIconFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "historyFileThumbIconFgSelected", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "historyFileThumbRadialFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "historyFileThumbRadialFgSelected", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "historyVideoMessageProgressFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "msgWaveformInActive", &M3SchemeRoles::primary, 255 },
	{ "msgWaveformInActiveSelected", &M3SchemeRoles::primary, 255 },
	{ "msgWaveformInInactive", &M3SchemeRoles::outlineVariant, 255 },
	{ "msgWaveformInInactiveSelected", &M3SchemeRoles::outlineVariant, 255 },
	{ "msgWaveformOutActive", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgWaveformOutActiveSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "msgWaveformOutInactive", &M3SchemeRoles::outline, 255 },
	{ "msgWaveformOutInactiveSelected", &M3SchemeRoles::outline, 255 },
	{ "msgBotKbOverBgAdd", &M3SchemeRoles::onSurface, 32 },
	{ "msgBotKbIconFg", &M3SchemeRoles::onSurface, 255 },
	{ "msgBotKbRippleBg", &M3SchemeRoles::onSurface, 32 },
	{ "mediaInFg", &M3SchemeRoles::onSurface, 255 },
	{ "mediaInFgSelected", &M3SchemeRoles::onSurface, 255 },
	{ "mediaOutFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "mediaOutFgSelected", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "youtubePlayIconBg", &M3SchemeRoles::scrim, 200 },
	{ "youtubePlayIconFg", &M3SchemeRoles::fixedWhite, 255 },
	{ "videoPlayIconBg", &M3SchemeRoles::scrim, 127 },
	{ "videoPlayIconFg", &M3SchemeRoles::fixedWhite, 255 },
	{ "toastBg", &M3SchemeRoles::inverseSurface, 229 },
	{ "toastFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "historyToDownBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "historyToDownBgOver", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "historyToDownBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "historyToDownFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "historyToDownFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "historyToDownShadow", &M3SchemeRoles::shadow, 64 },
	{ "historyComposeAreaBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "historyComposeAreaFg", &M3SchemeRoles::onSurface, 255 },
	{ "historyComposeAreaFgService", &M3SchemeRoles::outline, 255 },
	{ "historyComposeIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "historyComposeIconFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "historySendIconFg", &M3SchemeRoles::primary, 255 },
	{ "historySendIconFgOver", &M3SchemeRoles::primary, 255 },
	{ "historyPinnedBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "historyReplyBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "historyReplyIconFg", &M3SchemeRoles::primary, 255 },
	{ "historyReplyCancelFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "historyReplyCancelFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "historyComposeButtonBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "historyComposeButtonBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "historyComposeButtonBgRipple", &M3SchemeRoles::onSurface, 40 },
	{ "mapPointDrop", &M3SchemeRoles::error, 255 },
	{ "mapPointDot", &M3SchemeRoles::onError, 255 },
	{ "overviewCheckBg", &M3SchemeRoles::scrim, 64 },
	{ "overviewCheckBgActive", &M3SchemeRoles::primary, 255 },
	{ "overviewCheckBorder", &M3SchemeRoles::surface, 255 },
	{ "overviewCheckFgActive", &M3SchemeRoles::onPrimary, 255 },
	{ "overviewPhotoSelectOverlay", &M3SchemeRoles::primary, 51 },
	{ "profileStatusFgOver", &M3SchemeRoles::primary, 255 },
	{ "profileVerifiedCheckBg", &M3SchemeRoles::primary, 255 },
	{ "profileVerifiedCheckFg", &M3SchemeRoles::onPrimary, 255 },
	{ "profileAdminStartFg", &M3SchemeRoles::primary, 255 },
	{ "notificationsBoxMonitorFg", &M3SchemeRoles::onSurface, 255 },
	{ "notificationsBoxScreenBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "notificationSampleUserpicFg", &M3SchemeRoles::primary, 255 },
	{ "notificationSampleCloseFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "notificationSampleTextFg", &M3SchemeRoles::onSurface, 255 },
	{ "notificationSampleNameFg", &M3SchemeRoles::onSurface, 255 },
	{ "mainMenuBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "mainMenuCoverBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "mainMenuCloudFg", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "mainMenuCloudBg", &M3SchemeRoles::secondaryContainer, 255 },
	{ "mediaPlayerBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "mediaPlayerActiveFg", &M3SchemeRoles::primary, 255 },
	{ "mediaPlayerInactiveFg", &M3SchemeRoles::outlineVariant, 255 },
	{ "mediaPlayerDisabledFg", &M3SchemeRoles::outline, 255 },
	{ "mediaviewFileBg", &M3SchemeRoles::scrim, 200 },
	{ "mediaviewFileNameFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewFileSizeFg", &M3SchemeRoles::fixedWhite, 178 },
	{ "mediaviewFileRedCornerFg", &M3SchemeRoles::error, 255 },
	{ "mediaviewFileYellowCornerFg", &M3SchemeRoles::tertiary, 255 },
	{ "mediaviewFileGreenCornerFg", &M3SchemeRoles::primary, 255 },
	{ "mediaviewFileBlueCornerFg", &M3SchemeRoles::secondary, 255 },
	{ "mediaviewFileExtFg", &M3SchemeRoles::onPrimary, 255 },
	{ "mediaviewMenuBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "mediaviewMenuBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "mediaviewMenuBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "mediaviewMenuFg", &M3SchemeRoles::onSurface, 255 },
	{ "mediaviewBg", &M3SchemeRoles::scrim, 128 },
	{ "mediaviewVideoBg", &M3SchemeRoles::fixedBlack, 255 },
	{ "mediaviewControlBg", &M3SchemeRoles::scrim, 166 },
	{ "mediaviewControlFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewCaptionBg", &M3SchemeRoles::scrim, 166 },
	{ "mediaviewCaptionFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewTextLinkFg", &M3SchemeRoles::primary, 255 },
	{ "mediaviewSaveMsgBg", &M3SchemeRoles::scrim, 166 },
	{ "mediaviewSaveMsgFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewPlaybackActive", &M3SchemeRoles::primary, 255 },
	{ "mediaviewPlaybackInactive", &M3SchemeRoles::fixedWhite, 76 },
	{ "mediaviewPlaybackActiveOver", &M3SchemeRoles::primary, 255 },
	{ "mediaviewPlaybackInactiveOver", &M3SchemeRoles::fixedWhite, 102 },
	{ "mediaviewPlaybackProgressFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewPlaybackIconFg", &M3SchemeRoles::fixedWhite, 230 },
	{ "mediaviewPlaybackIconFgOver", &M3SchemeRoles::fixedWhite, 255 },
	{ "mediaviewPlaybackIconRipple", &M3SchemeRoles::fixedWhite, 30 },
	{ "mediaviewPipControlsFg", &M3SchemeRoles::fixedWhite, 220 },
	{ "mediaviewPipControlsFgOver", &M3SchemeRoles::fixedWhite, 255 },
	{ "mediaviewPipPlaybackActive", &M3SchemeRoles::primary, 220 },
	{ "mediaviewPipPlaybackInactive", &M3SchemeRoles::fixedWhite, 76 },
	{ "mediaviewTransparentBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "mediaviewTransparentFg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "notificationBg", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "callBg", &M3SchemeRoles::surfaceContainerLowest, 242 },
	{ "callBgOpaque", &M3SchemeRoles::surfaceContainerLowest, 255 },
	{ "callBgButton", &M3SchemeRoles::surfaceContainerHigh, 127 },
	{ "callNameFg", &M3SchemeRoles::onSurface, 255 },
	{ "callStatusFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "callIconBg", &M3SchemeRoles::surfaceContainerHigh, 31 },
	{ "callIconFg", &M3SchemeRoles::onSurface, 255 },
	{ "callIconBgActive", &M3SchemeRoles::primary, 229 },
	{ "callIconFgActive", &M3SchemeRoles::onPrimary, 255 },
	{ "callIconActiveRipple", &M3SchemeRoles::onPrimary, 40 },
	{ "callAnswerBg", &M3SchemeRoles::primary, 255 },
	{ "callAnswerRipple", &M3SchemeRoles::onPrimary, 40 },
	{ "callAnswerBgOuter", &M3SchemeRoles::primary, 38 },
	{ "callHangupBg", &M3SchemeRoles::error, 255 },
	{ "callHangupRipple", &M3SchemeRoles::onError, 40 },
	{ "callMuteRipple", &M3SchemeRoles::onSurface, 18 },
	{ "groupCallBg", &M3SchemeRoles::surfaceContainerLowest, 255 },
	{ "groupCallActiveFg", &M3SchemeRoles::primary, 255 },
	{ "groupCallMembersBg", &M3SchemeRoles::surfaceContainerLow, 255 },
	{ "groupCallMembersBgOver", &M3SchemeRoles::surfaceContainer, 255 },
	{ "groupCallMembersBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "groupCallMembersFg", &M3SchemeRoles::onSurface, 255 },
	{ "groupCallMemberActiveIcon", &M3SchemeRoles::primary, 255 },
	{ "groupCallMemberActiveStatus", &M3SchemeRoles::primary, 255 },
	{ "groupCallMemberInactiveIcon", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "groupCallMemberInactiveStatus", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "groupCallMemberMutedIcon", &M3SchemeRoles::error, 255 },
	{ "groupCallMemberNotJoinedStatus", &M3SchemeRoles::outline, 255 },
	{ "groupCallIconFg", &M3SchemeRoles::onSurface, 255 },
	{ "groupCallLive1", &M3SchemeRoles::primary, 255 },
	{ "groupCallLive2", &M3SchemeRoles::secondary, 255 },
	{ "groupCallMuted1", &M3SchemeRoles::outline, 255 },
	{ "groupCallMuted2", &M3SchemeRoles::outlineVariant, 255 },
	{ "groupCallForceMutedBar1", &M3SchemeRoles::error, 255 },
	{ "groupCallForceMutedBar2", &M3SchemeRoles::errorContainer, 255 },
	{ "groupCallForceMutedBar3", &M3SchemeRoles::outline, 255 },
	{ "groupCallForceMuted1", &M3SchemeRoles::error, 255 },
	{ "groupCallForceMuted2", &M3SchemeRoles::errorContainer, 255 },
	{ "groupCallForceMuted3", &M3SchemeRoles::outline, 255 },
	{ "groupCallMenuBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "groupCallMenuBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "groupCallMenuBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "groupCallLeaveBg", &M3SchemeRoles::error, 127 },
	{ "groupCallLeaveBgRipple", &M3SchemeRoles::error, 158 },
	{ "groupCallVideoTextFg", &M3SchemeRoles::inverseOnSurface, 224 },
	{ "groupCallVideoSubTextFg", &M3SchemeRoles::inverseOnSurface, 192 },
	{ "callBarBg", &M3SchemeRoles::primaryContainer, 255 },
	{ "callBarMuteRipple", &M3SchemeRoles::onPrimaryContainer, 30 },
	{ "callBarBgMuted", &M3SchemeRoles::surfaceContainerHighest, 255 },
	{ "callBarFg", &M3SchemeRoles::onPrimaryContainer, 255 },
	{ "importantTooltipBg", &M3SchemeRoles::inverseSurface, 229 },
	{ "importantTooltipFg", &M3SchemeRoles::inverseOnSurface, 255 },
	{ "importantTooltipFgLink", &M3SchemeRoles::inversePrimary, 255 },
	{ "outdatedFg", &M3SchemeRoles::onErrorContainer, 255 },
	{ "outdateSoonBg", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "outdatedBg", &M3SchemeRoles::errorContainer, 255 },
	{ "spellUnderline", &M3SchemeRoles::error, 136 },
	{ "walletTitleBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleButtonBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleButtonFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTitleButtonBgOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "walletTitleButtonFgOver", &M3SchemeRoles::onSurface, 255 },
	{ "walletTitleButtonBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleButtonFgActive", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTitleButtonBgActiveOver", &M3SchemeRoles::surfaceContainerHigh, 255 },
	{ "walletTitleButtonFgActiveOver", &M3SchemeRoles::onSurface, 255 },
	{ "walletTitleButtonCloseBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleButtonCloseFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTitleButtonCloseBgOver", &M3SchemeRoles::error, 255 },
	{ "walletTitleButtonCloseFgOver", &M3SchemeRoles::onError, 255 },
	{ "walletTitleButtonCloseBgActive", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletTitleButtonCloseFgActive", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTitleButtonCloseBgActiveOver", &M3SchemeRoles::error, 255 },
	{ "walletTitleButtonCloseFgActiveOver", &M3SchemeRoles::onError, 255 },
	{ "walletTopBg", &M3SchemeRoles::surfaceContainer, 255 },
	{ "walletBalanceFg", &M3SchemeRoles::onSurface, 255 },
	{ "walletSubBalanceFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTopLabelFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "walletTopIconFg", &M3SchemeRoles::primary, 255 },
	{ "walletTopIconRipple", &M3SchemeRoles::onSurface, 18 },
	{ "sideBarBg", &M3SchemeRoles::surface, 255 },
	{ "sideBarBgActive", &M3SchemeRoles::secondaryContainer, 255 },
	{ "sideBarBgRipple", &M3SchemeRoles::onSurface, 30 },
	{ "sideBarTextFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "sideBarTextFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "sideBarIconFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "sideBarIconFgActive", &M3SchemeRoles::onSecondaryContainer, 255 },
	{ "sideBarBadgeBg", &M3SchemeRoles::primary, 255 },
	{ "sideBarBadgeBgActive", &M3SchemeRoles::primary, 255 },
	{ "sideBarBadgeBgMuted", &M3SchemeRoles::secondaryContainer, 255 },
	{ "sideBarBadgeBgMutedActive", &M3SchemeRoles::secondaryContainer, 255 },
	{ "sideBarBadgeFg", &M3SchemeRoles::onPrimary, 255 },
	{ "songCoverOverlayFg", &M3SchemeRoles::scrim, 102 },
	{ "photoEditorItemBaseHandleFg", &M3SchemeRoles::primary, 255 },
	{ "premiumButtonBg1", &M3SchemeRoles::tertiary, 255 },
	{ "premiumButtonBg2", &M3SchemeRoles::primary, 255 },
	{ "premiumButtonBg3", &M3SchemeRoles::secondary, 255 },
	{ "premiumButtonFg", &M3SchemeRoles::onPrimary, 255 },
	{ "premiumIconBg1", &M3SchemeRoles::tertiary, 255 },
	{ "premiumIconBg2", &M3SchemeRoles::primary, 255 },
	{ "premiumIconBg3", &M3SchemeRoles::secondary, 255 },
	{ "statisticsChartInactive", &M3SchemeRoles::onSurfaceVariant, 153 },
	{ "statisticsChartActive", &M3SchemeRoles::onSurface, 216 },
	{ "statisticsChartLineBlue", &M3SchemeRoles::primary, 255 },
	{ "statisticsChartLineGreen", &M3SchemeRoles::secondary, 255 },
	{ "statisticsChartLineRed", &M3SchemeRoles::error, 255 },
	{ "statisticsChartLineGolden", &M3SchemeRoles::tertiary, 255 },
	{ "statisticsChartLineLightblue", &M3SchemeRoles::primaryContainer, 255 },
	{ "statisticsChartLineLightgreen", &M3SchemeRoles::secondaryContainer, 255 },
	{ "statisticsChartLineOrange", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "statisticsChartLineIndigo", &M3SchemeRoles::outline, 255 },
	{ "statisticsChartLinePurple", &M3SchemeRoles::inversePrimary, 255 },
	{ "statisticsChartLineCyan", &M3SchemeRoles::outlineVariant, 255 },
	{ "creditsBg1", &M3SchemeRoles::tertiary, 255 },
	{ "creditsBg2", &M3SchemeRoles::primary, 255 },
	{ "creditsBg3", &M3SchemeRoles::secondary, 255 },
	{ "creditsFg", &M3SchemeRoles::onPrimary, 255 },
	{ "creditsStroke", &M3SchemeRoles::tertiaryContainer, 255 },
	{ "currencyFg", &M3SchemeRoles::tertiary, 255 },
	{ "rankAdminFg", &M3SchemeRoles::secondary, 255 },
	{ "rankOwnerFg", &M3SchemeRoles::primary, 255 },
	{ "rankUserFg", &M3SchemeRoles::onSurfaceVariant, 255 },
	{ "dialogsMentionIconFg", &M3SchemeRoles::primary, 255 },
	{ "dialogsReactionIconFg", &M3SchemeRoles::primary, 255 },
	{ "dialogsPollIconFg", &M3SchemeRoles::primary, 255 },
};

// Compile-time check that all keys are covered
static_assert(sizeof(kMappingTable) / sizeof(kMappingTable[0]) == 586, "Explicit M3 mapping must cover all 586 tokens!");

static M3SchemeRoles CurrentRoles;
static QByteArray kNativePaletteSnapshot;

void CaptureNativePaletteSnapshot() {
	kNativePaletteSnapshot = style::main_palette::save();
}

const M3SchemeRoles &CurrentM3Roles() {
	if (!CurrentRoles.primary.isValid()) {
		CurrentRoles = GenerateM3SchemeFromSeed(GetM3SeedColor(), true);
	}
	return CurrentRoles;
}

void ApplyM3Scheme(const QColor &seed, bool isDark) {
	const auto &config = CurrentConfig();
	Ui::SetMaterialSettingsCards(!config.classicTelegramSettings);
	Ui::SetMaterialSideBarPill(config.materialSidebar);

	const auto setColor = [](QLatin1String key, const QColor &c, int alpha = -1) {
		style::main_palette::setColor(
			key,
			c.red(),
			c.green(),
			c.blue(),
			(alpha >= 0) ? alpha : c.alpha());
	};

	if (!config.materialPalette) {
		Window::Theme::ReloadActiveNativePalette();
		const auto nativeAccent = st::windowBgActive->c.isValid()
			? st::windowBgActive->c
			: seed;
		CurrentRoles = GenerateM3SchemeFromSeed(
			nativeAccent,
			isDark,
			0,
			0.0);
	} else {
		CurrentRoles = GenerateM3SchemeFromSeed(
			seed,
			isDark,
			config.m3ColorSchemeVariant,
			config.m3ContrastLevel);
		const auto &roles = CurrentRoles;
		for (const auto &entry : kMappingTable) {
			const auto base = roles.*(entry.role);
			const auto alpha = (entry.alpha == 255) ? base.alpha() : entry.alpha;
			style::main_palette::setColor(
				QLatin1String(entry.key),
				base.red(),
				base.green(),
				base.blue(),
				alpha);
		}

		// Ensure crisp, unmistakable text selection inside message bubbles (M3 guidelines)
		const auto outSelectedBg = Ui::BlendColors(
			roles.primaryContainer,
			roles.primary,
			isDark ? 0.42 : 0.34);
		const auto inSelectedBg = Ui::BlendColors(
			roles.surfaceContainerHigh,
			roles.primary,
			isDark ? 0.34 : 0.28);
		setColor(QLatin1String("msgOutBgSelected"), outSelectedBg, 255);
		setColor(QLatin1String("msgInBgSelected"), inSelectedBg, 255);
		setColor(QLatin1String("msgSelectOverlay"), roles.primary, 96);
		setColor(
			QLatin1String("msgFileInBgSelected"),
			Ui::BlendColors(roles.surfaceContainerHighest, roles.primary, 0.30),
			255);
	}
	const auto &roles = CurrentRoles;

	if (config.materialSidebar) {
		// Make active folder pill clearly visible and high-contrast across all 10 M3 variants
		// (including Content, Fidelity and Monochrome where onPrimaryContainer can be dark in dark mode)
		const auto sideBarBg = roles.surfaceContainerLow;
		const auto activePillBg = Ui::BlendColors(
			roles.secondaryContainer,
			roles.primary,
			isDark ? 0.34 : 0.22);
		const auto pickContrastOn = [&](const QColor &bg, const QColor &preferred) -> QColor {
			const auto bgLum = bg.lightness();
			if (bgLum < 130) {
				return (preferred.lightness() >= 175) ? preferred : QColor(245, 243, 250);
			}
			return (preferred.lightness() <= 85) ? preferred : QColor(26, 24, 31);
		};
		const auto activeIconFg = pickContrastOn(
			activePillBg,
			isDark ? roles.onSurface : roles.onSecondaryContainer);
		const auto activeTextFg = pickContrastOn(
			sideBarBg,
			roles.primary);
		setColor(QLatin1String("sideBarBg"), sideBarBg, 255);
		setColor(QLatin1String("sideBarBgActive"), activePillBg, 255);
		setColor(QLatin1String("sideBarTextFgActive"), activeTextFg, 255);
		setColor(QLatin1String("sideBarIconFgActive"), activeIconFg, 255);
	} else if (config.materialPalette) {
		// Classic flat sidebar without M3 pill emphasis
		const auto sideBarBg = roles.surfaceContainerLow;
		const auto activeBg = roles.surfaceContainerHigh;
		setColor(QLatin1String("sideBarBg"), sideBarBg, 255);
		setColor(QLatin1String("sideBarBgActive"), activeBg, 255);
		setColor(QLatin1String("sideBarTextFgActive"), roles.primary, 255);
		setColor(QLatin1String("sideBarIconFgActive"), roles.primary, 255);
	}

	style::internal::ResetIcons();
	QPixmapCache::clear();
	style::NotifyPaletteChanged();
	for (const auto widget : QApplication::allWidgets()) {
		widget->update();
	}
}

QString ChatBgModeTitle(int mode) {
	switch (mode) {
	case 1: return Tr(u"Сетка"_q, u"Grid"_q);
	case 2: return Tr(u"Градиент темы"_q, u"Theme gradient"_q);
	case 3: return Tr(u"Однотонный"_q, u"Solid color"_q);
	case 4: return Tr(u"Узор: точки"_q, u"Pattern: dots"_q);
	case 5: return Tr(u"Узор: диагональ"_q, u"Pattern: diagonal"_q);
	case 6: return Tr(u"Узор: волны"_q, u"Pattern: waves"_q);
	case 7: return Tr(u"Узор: круги"_q, u"Pattern: circles"_q);
	case 8: return Tr(u"Своя картинка"_q, u"Custom image"_q);
	default: return Tr(u"Стандартный (тема)"_q, u"Default (theme)"_q);
	}
}

namespace {

struct BgCacheKey {
	int w = 0;
	int h = 0;
	int mode = 0;
	int dpr100 = 100;
	QRgb surface = 0;
	QRgb primary = 0;
	QRgb secondaryContainer = 0;
	QString imagePath;
	qint64 mtime = 0;

	bool operator==(const BgCacheKey &o) const = default;
};

struct BgCacheSlot {
	BgCacheKey key;
	QPixmap pixmap;
	uint64 lastUsed = 0;
};

constexpr int kBgCacheSlots = 4;

struct UiCacheState {
	BgCacheSlot bg[kBgCacheSlots];
	uint64 tick = 0;
	QPixmap snowDark;
	QPixmap snowLight;
};

UiCacheState &CacheState() {
	static UiCacheState state;
	return state;
}

} // namespace

bool PaintChatBackground(
		QPainter &p,
		const QRect &fullRect,
		const QRect &clipRect,
		int mode,
		const QString &imagePath) {
	if (mode <= 0 || fullRect.width() <= 0 || fullRect.height() <= 0) {
		return false;
	}
	const auto &roles = CurrentM3Roles();
	const auto isDark = roles.surface.lightness() < 128;
	const auto w = fullRect.width();
	const auto h = fullRect.height();
	const auto dpr = std::max(1.0, p.device() ? p.device()->devicePixelRatioF() : 1.0);

	// 4-slot LRU cache per (size, mode, palette, image mtime) so Custom preview card
	// and main chat background never evict each other during scroll or snow frames.
	qint64 mtime = 0;
	if (mode == 8 && !imagePath.isEmpty()) {
		const auto fi = QFileInfo(imagePath);
		mtime = fi.exists() ? fi.lastModified().toMSecsSinceEpoch() : 0;
	}
	const auto key = BgCacheKey{
		.w = w,
		.h = h,
		.mode = mode,
		.dpr100 = int(std::round(dpr * 100.0)),
		.surface = roles.surface.rgba(),
		.primary = roles.primary.rgba(),
		.secondaryContainer = roles.secondaryContainer.rgba(),
		.imagePath = (mode == 8) ? imagePath : QString(),
		.mtime = mtime,
	};

	auto &cache = CacheState();
	BgCacheSlot *hit = nullptr;
	int lruIdx = 0;
	for (int i = 0; i < kBgCacheSlots; ++i) {
		if (!cache.bg[i].pixmap.isNull() && cache.bg[i].key == key) {
			hit = &cache.bg[i];
			hit->lastUsed = ++cache.tick;
			break;
		}
		if (cache.bg[i].pixmap.isNull()
			|| (!cache.bg[lruIdx].pixmap.isNull()
				&& cache.bg[i].lastUsed < cache.bg[lruIdx].lastUsed)) {
			lruIdx = i;
		}
	}

	if (!hit) {
		hit = &cache.bg[lruIdx];
		hit->key = key;
		hit->pixmap = QPixmap();
		hit->lastUsed = ++cache.tick;

		QPixmap buf(int(std::ceil(w * dpr)), int(std::ceil(h * dpr)));
		buf.setDevicePixelRatio(dpr);
		buf.fill(Qt::transparent);
		QPainter bp(&buf);
		bool ok = true;

		if (mode == 2) {
			auto c1 = roles.surfaceContainerLowest;
			auto c2 = roles.surfaceContainerLow;
			auto c3 = Ui::BlendColors(
				roles.surfaceContainer,
				roles.secondaryContainer,
				isDark ? 0.16 : 0.12);
			QLinearGradient grad(0, 0, w, h);
			grad.setColorAt(0.0, c1);
			grad.setColorAt(0.5, c2);
			grad.setColorAt(1.0, c3);
			bp.fillRect(0, 0, w, h, grad);
		} else if (mode == 3) {
			bp.fillRect(0, 0, w, h, roles.surface);
		} else if (mode == 8 && !imagePath.isEmpty()) {
			QImageReader reader(imagePath);
			reader.setAutoTransform(true);
			const auto img = reader.read();
			if (!img.isNull()) {
				const auto src = QPixmap::fromImage(img);
				const auto bw = float64(src.width());
				const auto bh = float64(src.height());
				const auto scale = std::max(w / bw, h / bh);
				const auto sw = bw * scale;
				const auto sh = bh * scale;
				const auto left = (w - sw) * 0.5;
				const auto top = (h - sh) * 0.5;
				bp.setRenderHint(QPainter::SmoothPixmapTransform, true);
				bp.drawPixmap(QRectF(left, top, sw, sh), src, src.rect());
			} else {
				ok = false;
			}
		} else {
			bp.fillRect(0, 0, w, h, roles.surface);
			bp.setRenderHint(QPainter::Antialiasing, true);

			if (mode == 4) {
				const auto color = isDark ? QColor(255, 255, 255, 0x26) : QColor(0, 0, 0, 0x1A);
				bp.setPen(Qt::NoPen);
				bp.setBrush(color);
				const auto step = float64(style::ConvertScale(24));
				const auto r = std::max(1.2, style::ConvertScale(16) / 10.0);
				for (auto x = step * 0.5; x < w; x += step) {
					for (auto y = step * 0.5; y < h; y += step) {
						bp.drawEllipse(QPointF(x, y), r, r);
					}
				}
			} else if (mode == 5) {
				const auto color = isDark ? QColor(255, 255, 255, 0x1C) : QColor(0, 0, 0, 0x12);
				bp.setPen(QPen(color, std::max(1.0, style::ConvertScale(1) * 0.9)));
				bp.setBrush(Qt::NoBrush);
				const auto step = float64(style::ConvertScale(24));
				for (auto x = -float64(h); x < w + h; x += step) {
					bp.drawLine(QPointF(x, 0), QPointF(x + h, h));
				}
			} else if (mode == 6) {
				auto color = roles.primary;
				color.setAlphaF(isDark ? 0.22 : 0.16);
				bp.setPen(QPen(color, std::max(1.0, style::ConvertScale(1) * 1.1)));
				bp.setBrush(Qt::NoBrush);
				const auto stepY = float64(style::ConvertScale(28));
				const auto amp = float64(style::ConvertScale(7));
				const auto waveLen = float64(style::ConvertScale(64));
				constexpr auto kTwoPi = 6.283185307179586;
				for (auto y = stepY * 0.5; y < h + stepY; y += stepY) {
					QPainterPath path;
					path.moveTo(0, y);
					for (auto x = 0.0; x <= w + 12.0; x += 12.0) {
						const auto yy = y + std::sin(x * kTwoPi / waveLen) * amp;
						path.lineTo(x, yy);
					}
					bp.drawPath(path);
				}
			} else if (mode == 7) {
				auto color = roles.primary;
				color.setAlphaF(isDark ? 0.22 : 0.16);
				bp.setPen(QPen(color, std::max(1.2, style::ConvertScale(1) * 1.1)));
				bp.setBrush(Qt::NoBrush);
				const auto step = float64(style::ConvertScale(44));
				const auto rBig = float64(style::ConvertScale(13));
				const auto rSmall = float64(style::ConvertScale(6));
				int rowIdx = 0;
				for (auto y = step * 0.5; y < h + step; y += step) {
					const auto offsetX = (rowIdx % 2 == 1) ? (step * 0.5) : 0.0;
					int colIdx = 0;
					for (auto x = -step * 0.5 + offsetX; x < w + step; x += step) {
						const auto r = (colIdx % 2 == 0) ? rBig : rSmall;
						bp.drawEllipse(QPointF(x, y), r, r);
						++colIdx;
					}
					++rowIdx;
				}
			} else {
				const auto color = isDark ? QColor(255, 255, 255, 0x1D) : QColor(0, 0, 0, 0x13);
				bp.setPen(QPen(color, std::max(1.0, style::ConvertScale(1) * 0.85)));
				bp.setBrush(Qt::NoBrush);
				const auto step = float64(style::ConvertScale(26));
				for (auto x = step * 0.5; x < w; x += step) {
					bp.drawLine(QPointF(x, 0), QPointF(x, h));
				}
				for (auto y = step * 0.5; y < h; y += step) {
					bp.drawLine(QPointF(0, y), QPointF(w, y));
				}
			}
		}
		bp.end();
		if (ok) {
			hit->pixmap = std::move(buf);
		}
	}

	if (!hit || hit->pixmap.isNull()) {
		return false;
	}
	p.save();
	p.setClipRect(clipRect, Qt::IntersectClip);
	p.drawPixmap(fullRect.topLeft(), hit->pixmap);
	p.restore();
	return true;
}

namespace {

const QPixmap &SnowCrystalPixmap(bool isDark) {
	auto &cache = CacheState();
	auto &slot = isDark ? cache.snowDark : cache.snowLight;
	if (!slot.isNull()) {
		return slot;
	}
	const auto size = std::max(36, style::ConvertScale(18) * 2);
	QImage img(size, size, QImage::Format_ARGB32_Premultiplied);
	img.fill(Qt::transparent);
	QPainter cp(&img);
	cp.setRenderHint(QPainter::Antialiasing, true);
	const auto cx = size * 0.5;
	const auto cy = size * 0.5;
	const auto r = size * 0.42;
	QPen pen(isDark ? QColor(255, 255, 255) : QColor(0x4B, 0x7B, 0xEC));
	pen.setWidthF(std::max(1.6, size * 0.068));
	pen.setCapStyle(Qt::RoundCap);
	cp.setPen(pen);
	constexpr auto kPi = 3.14159265358979323846;
	for (int a = 0; a < 6; ++a) {
		const auto rad = a * (kPi / 3.0);
		const auto cosA = std::cos(rad);
		const auto sinA = std::sin(rad);
		cp.drawLine(QPointF(cx, cy), QPointF(cx + cosA * r, cy + sinA * r));
		const auto bx = cx + cosA * (r * 0.62);
		const auto by = cy + sinA * (r * 0.62);
		const auto branchLen = r * 0.30;
		for (int side = -1; side <= 1; side += 2) {
			const auto br = rad + side * (kPi / 3.0);
			cp.drawLine(
				QPointF(bx, by),
				QPointF(bx + std::cos(br) * branchLen, by + std::sin(br) * branchLen));
		}
	}
	cp.end();
	slot = QPixmap::fromImage(img);
	return slot;
}

double SnowFade(double y) {
	const auto t = std::clamp(std::min(y / 0.1, (1.0 - y) / 0.22), 0.0, 1.0);
	return t * t * (3.0 - 2.0 * t);
}

} // namespace

void PaintSnowfall(
		QPainter &p,
		const QRect &bounds,
		bool isDark,
		bool dense,
		QWidget *host) {
	if (LiteMode() || bounds.isEmpty()) {
		return;
	}
	static QElapsedTimer kEpoch = [] {
		QElapsedTimer t;
		t.start();
		return t;
	}();
	static constexpr double kPts[16][4] = {
		{0.05, 0.12, 1.00, 0.28}, {0.13, 0.45, 0.75, 0.34},
		{0.22, 0.24, 1.08, 0.24}, {0.31, 0.68, 0.85, 0.31},
		{0.40, 0.18, 0.92, 0.27}, {0.49, 0.54, 0.72, 0.36},
		{0.58, 0.30, 1.05, 0.22}, {0.66, 0.75, 0.80, 0.33},
		{0.75, 0.20, 0.96, 0.26}, {0.84, 0.60, 0.74, 0.35},
		{0.92, 0.36, 1.04, 0.25}, {0.18, 0.84, 0.68, 0.38},
		{0.45, 0.88, 0.90, 0.29}, {0.72, 0.46, 0.78, 0.32},
		{0.88, 0.80, 0.86, 0.30}, {0.09, 0.58, 0.82, 0.28},
	};

	const auto tSec = kEpoch.nsecsElapsed() * 1e-9;
	const auto particleStyle = std::clamp(CurrentConfig().snowParticleStyle, 0, 4);
	const auto &crystal = SnowCrystalPixmap(isDark);
	const auto w = double(bounds.width());
	const auto h = double(bounds.height());
	const auto count = (particleStyle == 3)
		? (dense ? 56 : 30)
		: (particleStyle == 2)
			? (dense ? 26 : 16)
			: (dense ? 48 : 24);
	const auto swayAmp = double(style::ConvertScale(particleStyle == 1 || particleStyle == 4 ? 14 : 8));
	const auto topPad = double(style::ConvertScale(10));
	const auto baseTint = isDark ? QColor(255, 255, 255) : QColor(0x4B, 0x7B, 0xEC);

	p.save();
	p.setClipRect(bounds, Qt::IntersectClip);
	p.translate(bounds.topLeft());
	p.setRenderHint(QPainter::Antialiasing, true);

	if (particleStyle == 2) {
		// Matrix digital rain (60-240 Hz crisp glyphs with bright head + fading tail)
		static const QString kGlyphs = u"01ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ"_q;
		auto mf = QFont(u"Consolas"_q);
		mf.setStyleHint(QFont::Monospace);
		mf.setPixelSize(std::max(style::ConvertScale(12), 9));
		mf.setWeight(QFont::DemiBold);
		p.setFont(mf);
		const auto stepY = double(style::ConvertScale(14));
		const auto tailLen = 5;
		const auto headColor = isDark ? QColor(0xD8, 0xFF, 0xE2) : QColor(0x0B, 0x7A, 0x3E);
		const auto trailColor = isDark ? QColor(0x2E, 0xE6, 0x72) : QColor(0x16, 0x9C, 0x52);
		for (int i = 0; i < count; ++i) {
			const auto k = i % 16;
			const auto colX = w * std::fmod(kPts[k][0] + (i / 16) * 0.293, 0.96) + style::ConvertScale(4);
			const auto speed = kPts[k][3] * (dense ? 0.55 : 0.68);
			auto yFrac = std::fmod(kPts[k][1] + i * 0.173 + tSec * speed, 1.35);
			if (yFrac < 0.0) yFrac += 1.35;
			const auto headY = h * yFrac - topPad;
			const auto tick = int(std::floor(tSec * 7.5)) + i * 11;
			for (int j = 0; j < tailLen; ++j) {
				const auto gy = headY - j * stepY;
				if (gy < -stepY || gy > h + stepY) continue;
				const auto fade = SnowFade(gy / h) * (1.0 - double(j) / double(tailLen));
				const auto alpha = int(std::round((j == 0 ? 210.0 : 155.0) * fade * (dense ? 0.78 : 0.68)));
				if (alpha <= 4) continue;
				auto c = (j == 0) ? headColor : trailColor;
				c.setAlpha(alpha);
				p.setPen(c);
				const auto ch = kGlyphs.at((tick + j * 7 + i * 3) % kGlyphs.size());
				p.drawText(QPointF(colX, gy), QString(ch));
			}
		}
	} else {
		static const QColor kSakuraDark[3] = {
			QColor(0xFF, 0xB8, 0xD6), QColor(0xFF, 0x94, 0xC2), QColor(0xFF, 0xD4, 0xE6)
		};
		static const QColor kSakuraLight[3] = {
			QColor(0xE8, 0x6B, 0x9F), QColor(0xF0, 0x82, 0xB2), QColor(0xD9, 0x55, 0x8C)
		};
		static const QColor kAutumnColors[4] = {
			QColor(0xE8, 0x96, 0x35), QColor(0xD6, 0x4E, 0x38), QColor(0xE0, 0x6E, 0x2F), QColor(0xE6, 0xB8, 0x45)
		};

		for (int i = 0; i < count; ++i) {
			const auto k = i % 16;
			const auto xBase = kPts[k][0];
			const auto yBase = kPts[k][1];
			const auto s = kPts[k][2];
			const auto speedMul = (particleStyle == 3)
				? (dense ? 1.55 : 1.75)
				: (particleStyle == 1 || particleStyle == 4)
					? (dense ? 0.19 : 0.24)
					: (dense ? 0.22 : 0.28);
			const auto speed = kPts[k][3] * speedMul;
			auto yFrac = std::fmod(yBase + i * 0.137 + tSec * speed, 1.18);
			if (yFrac < 0.0) {
				yFrac += 1.18;
			}
			const auto sway = (particleStyle == 3)
				? (-yFrac * style::ConvertScale(36))
				: (std::sin(tSec * (particleStyle == 0 ? 1.4 : 1.8) + i * 1.3) * swayAmp);
			auto px = w * std::fmod(xBase + (i / 16) * 0.327, 1.0) + sway;
			if (particleStyle == 3 && px < 0.0) px += w;
			const auto py = h * yFrac - topPad;
			auto alpha = isDark ? ((i % 2 == 0) ? 0xA8 : 0x72) : ((i % 2 == 0) ? 0x96 : 0x60);
			alpha = int(std::round(alpha * SnowFade(py / h) * (dense ? 0.70 : 0.62)));
			if (alpha <= 0) {
				continue;
			}

			if (particleStyle == 1) {
				// Sakura tumbling cherry blossom petal
				const auto col = isDark ? kSakuraDark[i % 3] : kSakuraLight[i % 3];
				const auto rx = style::ConvertScale(5.6) * s;
				const auto ry = style::ConvertScale(3.1) * s;
				const auto angle = std::fmod(tSec * ((i % 2 == 0) ? 42.0 : -34.0) + i * 51.0, 360.0);
				const auto tumble = 0.45 + 0.55 * std::abs(std::cos(tSec * 2.1 + i * 1.7));
				p.save();
				p.translate(px, py);
				p.rotate(angle);
				p.scale(1.0, tumble);
				auto c = col;
				c.setAlpha(alpha);
				p.setPen(Qt::NoPen);
				p.setBrush(c);
				QPainterPath petal;
				petal.moveTo(-rx, 0);
				petal.cubicTo(-rx * 0.4, -ry * 1.35, rx * 0.65, -ry * 1.15, rx, -ry * 0.25);
				petal.lineTo(rx * 0.65, 0);
				petal.lineTo(rx, ry * 0.25);
				petal.cubicTo(rx * 0.65, ry * 1.15, -rx * 0.4, ry * 1.35, -rx, 0);
				p.drawPath(petal);
				p.restore();
			} else if (particleStyle == 3) {
				// Rain sleek slanted droplets
				auto rc = isDark ? QColor(0x9A, 0xCA, 0xFF) : QColor(0x3B, 0x82, 0xE0);
				rc.setAlpha(alpha);
				const auto len = style::ConvertScale(11.0) * s;
				QPen pen(rc, std::max(1.0, style::ConvertScale(1.25)));
				pen.setCapStyle(Qt::RoundCap);
				p.setPen(pen);
				p.drawLine(QPointF(px, py), QPointF(px - len * 0.24, py + len));
			} else if (particleStyle == 4) {
				// Autumn leaves fluttering maple/oval leaf
				auto lc = kAutumnColors[i % 4];
				lc.setAlpha(alpha);
				const auto rx = style::ConvertScale(6.4) * s;
				const auto ry = style::ConvertScale(3.6) * s;
				const auto angle = std::fmod(tSec * ((i % 2 == 0) ? 35.0 : -29.0) + i * 43.0, 360.0);
				const auto flutter = 0.42 + 0.58 * std::abs(std::cos(tSec * 1.7 + i * 1.4));
				p.save();
				p.translate(px, py);
				p.rotate(angle);
				p.scale(1.0, flutter);
				p.setPen(Qt::NoPen);
				p.setBrush(lc);
				QPainterPath leaf;
				leaf.moveTo(-rx, 0);
				leaf.quadTo(0, -ry * 1.5, rx, 0);
				leaf.quadTo(0, ry * 1.5, -rx, 0);
				p.drawPath(leaf);
				auto stem = lc.darker(135);
				stem.setAlpha(std::min(255, alpha + 25));
				p.setPen(QPen(stem, std::max(0.9, style::ConvertScale(1.0))));
				p.drawLine(QPointF(-rx * 1.15, 0), QPointF(rx * 0.85, 0));
				p.restore();
			} else {
				// Default Snow (style 0)
				if (i % 3 == 0) {
					const auto half = style::ConvertScale(65) * 0.1 * s;
					const auto angle = std::fmod(tSec * ((i % 2 == 0) ? 28.0 : -22.0) + i * 37.0, 360.0);
					p.save();
					p.setOpacity(alpha / 255.0);
					p.translate(px, py);
					p.rotate(angle);
					p.drawPixmap(QRectF(-half, -half, half * 2.0, half * 2.0), crystal, crystal.rect());
					p.restore();
				} else {
					auto dotColor = baseTint;
					dotColor.setAlpha(alpha);
					p.setPen(Qt::NoPen);
					p.setBrush(dotColor);
					const auto r = style::ConvertScale(23) * 0.1 * s;
					p.drawEllipse(QPointF(px, py), r, r);
				}
			}
		}
	}

	p.restore();

	if (host && host->isVisible()
		&& !host->visibleRegion().isEmpty()
		&& (!host->window() || !host->window()->isMinimized())
		&& !host->property("_pgSnowPending").toBool()) {
		host->setProperty("_pgSnowPending", true);
		auto hz = 60.0;
		if (const auto scr = host->screen()) {
			const auto r = scr->refreshRate();
			if (r >= 60.0 && r <= 360.0) {
				hz = r;
			}
		}
		const auto minIntervalMs = dense ? 4 : 33;
		const auto intervalMs = std::max(minIntervalMs, int(std::floor(1000.0 / hz)));
		QTimer::singleShot(intervalMs, Qt::PreciseTimer, host, [wPtr = QPointer<QWidget>(host)] {
			if (wPtr) {
				wPtr->setProperty("_pgSnowPending", false);
				if (wPtr->isVisible()
					&& !wPtr->visibleRegion().isEmpty()
					&& (!wPtr->window() || !wPtr->window()->isMinimized())) {
					wPtr->update();
				}
			}
		});
	}
}

void TrimUiCaches() {
	if (!QApplication::instance()) {
		return;
	}
	auto &cache = CacheState();
	for (auto &slot : cache.bg) {
		slot.pixmap = QPixmap();
		slot.key = {};
		slot.lastUsed = 0;
	}
	cache.snowDark = QPixmap();
	cache.snowLight = QPixmap();
	QPixmapCache::clear();
}

} // namespace PixelGram

#ifdef Q_OS_WIN
#include <malloc.h>
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>

namespace PixelGram {
void TrimProcessMemoryWin() {
	_heapmin();
	::SetProcessWorkingSetSize(
		::GetCurrentProcess(),
		static_cast<SIZE_T>(-1),
		static_cast<SIZE_T>(-1));
}
} // namespace PixelGram
#endif
