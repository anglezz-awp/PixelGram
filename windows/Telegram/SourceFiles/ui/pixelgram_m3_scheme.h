#pragma once

#include <QtGui/QColor>
#include <QtCore/QRect>
#include <QtCore/QString>

class QPainter;
class QWidget;

namespace PixelGram {

// Official Google Material 3 / Material 3 Expressive design tokens (logical px).
namespace M3Tokens {
inline constexpr int CornerNone = 0;
inline constexpr int CornerExtraSmall = 4;
inline constexpr int CornerSmall = 8;
inline constexpr int CornerMedium = 12;
inline constexpr int CornerLarge = 16;
inline constexpr int CornerLargeIncreased = 20;
inline constexpr int CornerExtraLarge = 28;
inline constexpr int CornerExtraLargeIncreased = 32;
inline constexpr int CornerExtraExtraLarge = 48;

inline constexpr int ElevationLevel0 = 0;
inline constexpr int ElevationLevel1 = 1;
inline constexpr int ElevationLevel2 = 3;
inline constexpr int ElevationLevel3 = 6;

inline constexpr int StateHoverAlpha = 20;   // 8%
inline constexpr int StatePressedAlpha = 26; // 10%
inline constexpr int OutlineHairlineAlpha = 46; // 18%

inline constexpr int ChatBarHorizontalInset = 12;
inline constexpr int ChatBarVerticalInset = 4;
inline constexpr int ChatHeaderRadius = CornerExtraLarge;
inline constexpr int ChatPanelRadius = CornerLargeIncreased;
} // namespace M3Tokens

struct M3SchemeRoles {
	QColor primary;
	QColor onPrimary;
	QColor primaryContainer;
	QColor onPrimaryContainer;
	QColor secondary;
	QColor onSecondary;
	QColor secondaryContainer;
	QColor onSecondaryContainer;
	QColor tertiary;
	QColor onTertiary;
	QColor tertiaryContainer;
	QColor onTertiaryContainer;
	QColor error;
	QColor onError;
	QColor errorContainer;
	QColor onErrorContainer;
	QColor surface;
	QColor surfaceDim;
	QColor surfaceBright;
	QColor surfaceContainerLowest;
	QColor surfaceContainerLow;
	QColor surfaceContainer;
	QColor surfaceContainerHigh;
	QColor surfaceContainerHighest;
	QColor onSurface;
	QColor onSurfaceVariant;
	QColor outline;
	QColor outlineVariant;
	QColor shadow;
	QColor scrim;
	QColor inverseSurface;
	QColor inverseOnSurface;
	QColor inversePrimary;
	QColor fixedWhite = QColor(255, 255, 255);
	QColor fixedBlack = QColor(0, 0, 0);
};

[[nodiscard]] M3SchemeRoles GenerateM3SchemeFromSeed(
	const QColor &seed,
	bool isDark,
	int variant = 0,
	double contrast = 0.0);

[[nodiscard]] const M3SchemeRoles &CurrentM3Roles();
[[nodiscard]] QColor GetM3SeedColor();
void SetM3SeedColor(const QColor &color);
void CaptureNativePaletteSnapshot();
void ApplyM3Scheme(const QColor &seed, bool isDark);

[[nodiscard]] QString ChatBgModeTitle(int mode);
bool PaintChatBackground(
	QPainter &p,
	const QRect &fullRect,
	const QRect &clipRect,
	int mode,
	const QString &imagePath);
void PaintSnowfall(
	QPainter &p,
	const QRect &bounds,
	bool isDark,
	bool dense,
	QWidget *host = nullptr);
void TrimUiCaches();
#ifdef Q_OS_WIN
void TrimProcessMemoryWin();
#endif

} // namespace PixelGram
