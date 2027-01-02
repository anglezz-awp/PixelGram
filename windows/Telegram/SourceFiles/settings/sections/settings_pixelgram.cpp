/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "base/weak_ptr.h"
#include "core/version.h"
#include "intro/pixelgram_setup.h"
#include "mainwindow.h"
#include "window/main_window.h"
#include "styles/style_layers.h"
#include "settings/sections/settings_pixelgram.h"
#include "settings/sections/settings_pixelgram_plugins.h"
#include "core/pixelgram_link_guard.h"
#include "core/pixelgram_plugins.h"
#include "core/pixelgram_ws_proxy.h"
#include "boxes/share_box.h"
#include "ui/basic_click_handlers.h"
#include "ui/widgets/fields/input_field.h"
#include "ui/effects/ripple_animation.h"
#include "ui/layers/box_content.h"
#include "ui/ui_utility.h"
#include "ui/boxes/confirm_box.h"
#include "ui/layers/generic_box.h"
#include "window/themes/window_theme.h"
#include "window/themes/window_themes_embedded.h"
#include "storage/localstorage.h"

#include "settings/settings_common.h"
#include "settings/settings_common_session.h"
#include "settings/settings_builder.h"
#include "settings/sections/settings_main.h"
#include "data/data_session.h"
#include "main/main_session.h"
#include "data/data_chat_filters.h"
#include "core/application.h"
#include "core/core_settings.h"
#include "settings/pixelgram_settings.h"
#include "data/components/promo_suggestions.h"
#include "ui/style/style_core_font.h"
#include "ui/pixelgram_avatar_shapes.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/wrap/vertical_layout.h"
#include "ui/wrap/slide_wrap.h"
#include "ui/vertical_list.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/checkbox.h"
#include "ui/widgets/discrete_sliders.h"
#include "ui/widgets/labels.h"
#include "ui/widgets/popup_menu.h"
#include "ui/painter.h"
#include "window/window_session_controller.h"
#include "lang/lang_keys.h"
#include "styles/style_settings.h"
#include "styles/style_dialogs.h"
#include "styles/style_layers.h"
#include "styles/style_boxes.h"
#include "styles/style_menu_icons.h"

#include <QtGui/QPainterPath>
#include <QtGui/QLinearGradient>
#include <QtGui/QGuiApplication>
#include <QtGui/QClipboard>
#include <QtCore/QDateTime>
#include <QtCore/QDir>
#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QTimer>
#include <QtGui/QMouseEvent>
#include <QtWidgets/QApplication>
#include <QtWidgets/QFileDialog>
#include <array>
#include <cmath>

namespace Settings {
namespace {

using namespace Builder;
using namespace PixelGram;

// ------------------ Helper: Full-width Native Toggle Row (flush left, full-row click) ------------------
not_null<Ui::SettingsButton*> AddToggle(
		not_null<Ui::VerticalLayout*> container,
		rpl::producer<QString> text,
		bool checked,
		Fn<void(bool)> callback,
		Fn<void(bool)> *outSetter = nullptr) {
	const auto button = AddButtonWithIcon(container, std::move(text), st::settingsButtonNoIcon);
	button->setAllowTextLines(2);
	auto padding = button->st().padding;
	padding.setRight(70 + 16 + 12);
	button->setPaddingOverride(padding);
	const auto [toggle, checkView] = AddSeparatedToggle(button, st::settingsButtonNoIcon, checked);
	if (outSetter) {
		*outSetter = [=](bool val) {
			checkView->setChecked(val, anim::type::normal);
		};
	}
	const auto doToggle = [=] {
		const auto val = !checkView->checked();
		checkView->setChecked(val, anim::type::normal);
		callback(val);
	};
	button->setClickedCallback(doToggle);
	toggle->clicks() | rpl::on_next(doToggle, button->lifetime());
	return button;
}

// ------------------ Material 3 Hub Helpers ------------------
[[nodiscard]] QColor PgAlpha(QColor color, int alpha) {
	color.setAlpha(alpha);
	return color;
}

[[nodiscard]] QColor PgPageBg() {
	return CurrentM3Roles().surface;
}

[[nodiscard]] QColor PgCardBg(bool hovered = false) {
	const auto &roles = CurrentM3Roles();
	auto base = roles.surfaceContainer;
	if (std::abs(base.lightness() - roles.surface.lightness()) < 6) {
		base = Ui::BlendColors(roles.surface, roles.onSurface, 0.06);
	}
	return hovered ? Ui::BlendColors(base, roles.onSurface, 0.07) : base;
}

[[nodiscard]] QColor PgCardBorder() {
	return PgAlpha(CurrentM3Roles().outlineVariant, 70);
}

void PgPaintScallopedBadge(
		QPainter &p,
		const QRect &rect,
		const QColor &color,
		int lobes) {
	if (rect.isEmpty() || lobes <= 0) {
		return;
	}
	constexpr auto kPi = 3.14159265358979323846;
	auto hq = PainterHighQualityEnabler(p);
	p.save();
	p.setPen(Qt::NoPen);
	p.setBrush(color);
	const auto cx = rect.x() + rect.width() / 2.;
	const auto cy = rect.y() + rect.height() / 2.;
	const auto rx = rect.width() / 2.;
	const auto ry = rect.height() / 2.;
	if (lobes <= 4) {
		constexpr auto kSteps = 96;
		QPainterPath path;
		for (auto i = 0; i <= kSteps; ++i) {
			const auto theta = (2. * kPi * i) / kSteps;
			const auto r = 0.88 + 0.12 * std::cos(4. * theta);
			const auto px = cx + rx * r * std::cos(theta);
			const auto py = cy + ry * r * std::sin(theta);
			if (i == 0) {
				path.moveTo(px, py);
			} else {
				path.lineTo(px, py);
			}
		}
		path.closeSubpath();
		p.drawPath(path);
		p.restore();
		return;
	}
	constexpr auto kSteps = 120;
	QPainterPath path;
	for (auto i = 0; i <= kSteps; ++i) {
		const auto theta = (2. * kPi * i) / kSteps;
		const auto r = 0.90 + 0.10 * std::cos(double(lobes) * theta);
		const auto px = cx + rx * r * std::cos(theta);
		const auto py = cy + ry * r * std::sin(theta);
		if (i == 0) {
			path.moveTo(px, py);
		} else {
			path.lineTo(px, py);
		}
	}
	path.closeSubpath();
	p.drawPath(path);
	p.restore();
}

// ------------------ Android-style Live Theme Chat Preview Card ------------------
class PgChatPreviewCard final : public Ui::RpWidget {
public:
	PgChatPreviewCard(QWidget *parent) : RpWidget(parent) {
		resize(parent->width(), style::ConvertScale(192));
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);

		const auto &cfg = CurrentConfig();
		const auto &roles = CurrentM3Roles();
		const auto radius = style::ConvertScale(22);
		const auto cardRect = rect().adjusted(0, 0, -1, -1);
		QPainterPath cardClip;
		cardClip.addRoundedRect(QRectF(cardRect), radius, radius);
		p.save();
		p.setClipPath(cardClip);
		if (cfg.chatBgMode == 0
			|| !PixelGram::PaintChatBackground(p, cardRect, cardRect, cfg.chatBgMode, cfg.chatBgImagePath)) {
			p.fillRect(cardRect, PgCardBg());
		}
		if (cfg.snowInChat) {
			PixelGram::PaintSnowfall(
				p,
				cardRect,
				roles.surface.lightness() < 128,
				false,
				this);
		}
		p.restore();
		p.setPen(QPen(PgCardBorder(), 1.));
		p.setBrush(Qt::NoBrush);
		p.drawRoundedRect(cardRect, radius, radius);

		const auto pad = style::ConvertScale(16);
		const auto avSize = style::ConvertScale(36);
		const auto avRect = QRect(pad, pad, avSize, avSize);
		const auto avPath = AvatarShapePath(QRectF(avRect), cfg.avatarShape, cfg.avatarCornerRadius);
		p.save();
		p.setClipPath(avPath);
		p.fillRect(avRect, Ui::BlendColors(roles.surfaceContainerHigh, roles.primaryContainer, 0.55));
		p.restore();

		auto titleFont = st::semiboldFont->f;
		titleFont.setPixelSize(std::max(style::ConvertScale(14), 1));
		auto subFont = st::normalFont->f;
		subFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		const auto textX = pad + avSize + style::ConvertScale(10);
		p.setFont(titleFont);
		p.setPen(roles.onSurface);
		p.drawText(QRect(textX, pad, width() - textX - pad, style::ConvertScale(18)), Qt::AlignLeft | Qt::AlignVCenter, u"PixelGram"_q);
		p.setFont(subFont);
		p.setPen(roles.onSurfaceVariant);
		const auto meta = Tr(u"в сети • %1 • MD3"_q, u"online • %1 • MD3"_q).arg(M3VariantTitle(cfg.m3ColorSchemeVariant, false));
		p.drawText(QRect(textX, pad + style::ConvertScale(18), width() - textX - pad, style::ConvertScale(16)), Qt::AlignLeft | Qt::AlignVCenter, meta);

		// Incoming bubble
		const auto bH = style::ConvertScale(34);
		const auto bR = bH / 2.;
		auto msgFont = st::normalFont->f;
		msgFont.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto msgFm = QFontMetrics(msgFont);
		p.setFont(msgFont);

		const auto inText = Tr(u"Предпросмотр темы"_q, u"Theme preview"_q);
		const auto inW = std::min(msgFm.horizontalAdvance(inText) + style::ConvertScale(28), width() - 2 * pad - style::ConvertScale(40));
		const auto inRect = QRect(pad, pad + avSize + style::ConvertScale(14), inW, bH);
		p.setPen(Qt::NoPen);
		p.setBrush(roles.surfaceContainerHigh);
		p.drawRoundedRect(inRect, bR, bR);
		p.setPen(roles.onSurface);
		p.drawText(inRect, Qt::AlignCenter, inText);

		// Outgoing bubble
		const auto outText = Tr(u"Плавно, ярко, по-твоему ✓✓"_q, u"Smooth, expressive, yours ✓✓"_q);
		const auto outW = std::min(msgFm.horizontalAdvance(outText) + style::ConvertScale(28), width() - 2 * pad - style::ConvertScale(40));
		const auto outRect = QRect(width() - pad - outW, inRect.bottom() + style::ConvertScale(10), outW, bH);
		p.setPen(Qt::NoPen);
		p.setBrush(roles.primaryContainer);
		p.drawRoundedRect(outRect, bR, bR);
		p.setPen(roles.onPrimaryContainer);
		p.drawText(outRect, Qt::AlignCenter, outText);

		// 6 palette role dots centered at bottom
		const QColor dots[] = {
			roles.primary,
			roles.primaryContainer,
			roles.secondary,
			roles.secondaryContainer,
			roles.tertiary,
			roles.surfaceContainerHighest,
		};
		const auto dotSize = style::ConvertScale(18);
		const auto dotGap = style::ConvertScale(10);
		const auto totalDotsW = 6 * dotSize + 5 * dotGap;
		auto dx = (width() - totalDotsW) / 2;
		const auto dy = height() - pad - dotSize;
		for (const auto &c : dots) {
			p.setPen(QPen(PgCardBorder(), 1.));
			p.setBrush(c);
			p.drawEllipse(QRect(dx, dy, dotSize, dotSize));
			dx += dotSize + dotGap;
		}
	}
};

// ------------------ Helper: Row with 4 live palette preview dots ------------------
class PgSwatchOptionRow final : public Ui::RippleButton {
public:
	PgSwatchOptionRow(
		QWidget *parent,
		QString label,
		std::array<QColor, 4> dots,
		bool selected)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _label(std::move(label))
	, _dots(dots)
	, _selected(selected) {
		resize(100, style::ConvertScale(44));
		setCursor(style::cur_pointer);
		setAccessibleName(_label);
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		if (isOver()) {
			p.setPen(Qt::NoPen);
			p.setBrush(PgAlpha(roles.onSurface, 18));
			p.drawRoundedRect(rect().adjusted(6, 2, -6, -2), style::ConvertScale(12), style::ConvertScale(12));
		}
		auto ripple = PgAlpha(roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);

		const auto pad = style::ConvertScale(18);
		auto font = _selected ? st::semiboldFont->f : st::normalFont->f;
		font.setPixelSize(std::max(style::ConvertScale(14), 1));
		p.setFont(font);
		p.setPen(_selected ? roles.primary : roles.onSurface);
		const auto text = _selected ? (u"✓  "_q + _label) : _label;
		const auto dotSize = style::ConvertScale(14);
		const auto dotGap = style::ConvertScale(5);
		const auto dotsW = 4 * dotSize + 3 * dotGap;
		p.drawText(QRect(pad, 0, std::max(width() - 2 * pad - dotsW - style::ConvertScale(12), 10), height()), Qt::AlignLeft | Qt::AlignVCenter, text);

		auto dx = width() - pad - dotsW;
		const auto dy = (height() - dotSize) / 2;
		for (const auto &c : _dots) {
			p.setPen(QPen(PgAlpha(roles.outlineVariant, 90), 1.));
			p.setBrush(c);
			p.drawEllipse(QRect(dx, dy, dotSize, dotSize));
			dx += dotSize + dotGap;
		}
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(size(), style::ConvertScale(12));
	}

private:
	QString _label;
	std::array<QColor, 4> _dots;
	bool _selected = false;
};

void ShowThemeVariantBox(
		not_null<Window::SessionController*> controller,
		Fn<void(int)> onSelected) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Темы"_q, u"Themes"_q)));
		const auto seed = GetM3SeedColor();
		const auto isDark = Window::Theme::IsNightMode();
		const auto cur = CurrentConfig().m3ColorSchemeVariant;
		const auto contrast = CurrentConfig().m3ContrastLevel;
		for (auto i = 0; i != 10; ++i) {
			const auto r = GenerateM3SchemeFromSeed(seed, isDark, i, contrast);
			const auto dots = std::array<QColor, 4>{
				r.primary,
				r.primaryContainer,
				r.tertiary,
				r.surfaceContainerLowest,
			};
			const auto row = box->addRow(
				object_ptr<PgSwatchOptionRow>(box, M3VariantTitle(i, IsRussian()), dots, i == cur),
				style::margins(4, 1, 4, 1));
			row->setClickedCallback([=] {
				box->closeBox();
				onSelected(i);
			});
		}
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

void ShowContrastBox(
		not_null<Window::SessionController*> controller,
		Fn<void(double)> onSelected) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Контрастность М3"_q, u"M3 Contrast"_q)));
		const auto seed = GetM3SeedColor();
		const auto isDark = Window::Theme::IsNightMode();
		const auto variant = CurrentConfig().m3ColorSchemeVariant;
		const auto cur = CurrentConfig().m3ContrastLevel;
		struct Option {
			const char16_t *ru;
			const char16_t *en;
			double value;
		};
		const Option kOpts[] = {
			{ u"Мягкий (-0.3)", u"Soft (-0.3)", -0.3 },
			{ u"Стандарт (0.0)", u"Standard (0.0)", 0.0 },
			{ u"Повышенный (+0.5)", u"Medium (+0.5)", 0.5 },
			{ u"Высокий (+1.0)", u"High (+1.0)", 1.0 },
		};
		for (const auto &opt : kOpts) {
			const auto r = GenerateM3SchemeFromSeed(seed, isDark, variant, opt.value);
			const auto t = std::clamp((opt.value + 0.3) / 1.3, 0.0, 1.0);
			const auto d0 = Ui::BlendColors(r.onSurfaceVariant, r.onSurface, 0.25 + 0.75 * t);
			const auto d1 = Ui::BlendColors(r.surfaceContainerHighest, r.primary, 0.35 + 0.65 * t);
			const auto d2 = Ui::BlendColors(r.surfaceContainerHigh, r.onSurfaceVariant, 0.20 + 0.60 * t);
			const auto d3 = r.surfaceContainerLowest;
			const auto dots = std::array<QColor, 4>{ d0, d1, d2, d3 };
			const auto isSel = (std::abs(cur - opt.value) < 0.15);
			const auto row = box->addRow(
				object_ptr<PgSwatchOptionRow>(box, Tr(opt.ru, opt.en), dots, isSel),
				style::margins(4, 2, 4, 2));
			row->setClickedCallback([=] {
				box->closeBox();
				onSelected(opt.value);
			});
		}
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

struct AccentSwatch {
	const char16_t *ru;
	const char16_t *en;
	uint32 argb;
};

constexpr AccentSwatch kAccentSwatches[] = {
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

class PgAccentPickerWidget final : public Ui::RpWidget {
public:
	PgAccentPickerWidget(QWidget *parent, uint32 initialArgb)
	: RpWidget(parent)
	, _selected(initialArgb) {
		setMouseTracking(true);
		setCursor(style::cur_pointer);
		resize(style::ConvertScale(340), style::ConvertScale(312));
	}

	[[nodiscard]] uint32 selectedColor() const {
		return _selected;
	}

	void setSelectedColor(uint32 argb) {
		_selected = argb;
		update();
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);
		const auto isDark = Window::Theme::IsNightMode();
		const auto &cfg = CurrentConfig();
		const auto r = GenerateM3SchemeFromSeed(
			QColor::fromRgba(_selected),
			isDark,
			cfg.m3ColorSchemeVariant,
			cfg.m3ContrastLevel);

		// Top 3 preview pills: Кнопка / Ссылка / Чат ✓✓
		const auto pad = style::ConvertScale(8);
		const auto gap = style::ConvertScale(8);
		const auto pillH = style::ConvertScale(36);
		const auto pillW = std::max((width() - 2 * pad - 2 * gap) / 3, 20);
		auto pillFont = st::semiboldFont->f;
		pillFont.setPixelSize(std::max(style::ConvertScale(12), 1));
		p.setFont(pillFont);

		const struct PillSpec {
			const char16_t *ru;
			const char16_t *en;
			QColor bg;
			QColor fg;
		} pills[] = {
			{ u"Кнопка", u"Button", r.primaryContainer, r.onPrimaryContainer },
			{ u"Ссылка", u"Link", r.surfaceContainerLow, r.primary },
			{ u"Чат ✓✓", u"Chat ✓✓", Ui::BlendColors(r.surfaceContainerHigh, r.primaryContainer, 0.7), r.onPrimaryContainer },
		};
		for (auto i = 0; i != 3; ++i) {
			const auto pr = QRect(pad + i * (pillW + gap), pad, pillW, pillH);
			p.setPen(Qt::NoPen);
			p.setBrush(pills[i].bg);
			p.drawRoundedRect(pr, pillH / 2., pillH / 2.);
			p.setPen(pills[i].fg);
			p.drawText(pr, Qt::AlignCenter, Tr(pills[i].ru, pills[i].en));
		}

		// 4x3 grid of circular color swatches
		const auto gridTop = pad + pillH + style::ConvertScale(16);
		const auto cellW = width() / 4;
		const auto cellH = style::ConvertScale(80);
		const auto circleSize = style::ConvertScale(40);
		auto labelFont = st::normalFont->f;
		labelFont.setPixelSize(std::max(style::ConvertScale(10), 1));
		p.setFont(labelFont);

		for (auto i = 0; i != 12; ++i) {
			const auto col = i % 4;
			const auto row = i / 4;
			const auto cx = col * cellW + cellW / 2;
			const auto cy = gridTop + row * cellH + circleSize / 2;
			const auto cr = QRect(cx - circleSize / 2, cy - circleSize / 2, circleSize, circleSize);
			const auto isSel = ((kAccentSwatches[i].argb & 0xFFFFFF) == (_selected & 0xFFFFFF));
			if (isSel) {
				p.setPen(QPen(r.onSurface, style::ConvertScale(3)));
				p.setBrush(Qt::NoBrush);
				p.drawEllipse(cr.adjusted(-3, -3, 3, 3));
			}
			p.setPen(Qt::NoPen);
			p.setBrush(QColor::fromRgba(kAccentSwatches[i].argb));
			p.drawEllipse(cr);
			p.setPen(isSel ? r.onSurface : r.onSurfaceVariant);
			p.drawText(
				QRect(col * cellW, cy + circleSize / 2 + style::ConvertScale(4), cellW, style::ConvertScale(28)),
				Qt::AlignHCenter | Qt::AlignTop,
				Tr(kAccentSwatches[i].ru, kAccentSwatches[i].en));
		}
	}

	void mousePressEvent(QMouseEvent *e) override {
		const auto pad = style::ConvertScale(8);
		const auto pillH = style::ConvertScale(36);
		const auto gridTop = pad + pillH + style::ConvertScale(16);
		const auto cellW = width() / 4;
		const auto cellH = style::ConvertScale(80);
		if (e->pos().y() < gridTop || cellW <= 0) {
			return;
		}
		const auto col = std::clamp(e->pos().x() / cellW, 0, 3);
		const auto row = (e->pos().y() - gridTop) / cellH;
		if (row >= 0 && row < 3) {
			const auto idx = row * 4 + col;
			_selected = kAccentSwatches[idx].argb;
			update();
		}
	}

private:
	uint32 _selected = 0xFF917BBD;
};

class PgHsvColorPickerWidget final : public Ui::RpWidget {
public:
	PgHsvColorPickerWidget(QWidget *parent, const QColor &initial)
	: RpWidget(parent) {
		setColor(initial);
		setMouseTracking(true);
		setCursor(style::cur_cross);
		resize(style::ConvertScale(300), style::ConvertScale(210));
	}

	void setColor(const QColor &c) {
		if (!c.isValid()) return;
		float h = 0, s = 0, v = 0;
		c.getHsvF(&h, &s, &v);
		if (h >= 0.f) _hue = std::clamp(double(h), 0.0, 1.0);
		_sat = std::clamp(double(s), 0.0, 1.0);
		_val = std::clamp(double(v), 0.0, 1.0);
		update();
	}

	[[nodiscard]] QColor color() const {
		return QColor::fromHsvF(float(_hue), float(_sat), float(_val));
	}

	void setChangedCallback(Fn<void(const QColor&)> cb) {
		_onChanged = std::move(cb);
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);
		const auto svR = svRect();
		const auto hueR = hueRect();
		const auto rad = style::ConvertScale(12);

		// SV square
		p.save();
		QPainterPath svClip;
		svClip.addRoundedRect(svR, rad, rad);
		p.setClipPath(svClip);
		const auto pureHue = QColor::fromHsvF(float(_hue), 1.f, 1.f);
		QLinearGradient satGrad(svR.left(), 0, svR.right(), 0);
		satGrad.setColorAt(0.0, Qt::white);
		satGrad.setColorAt(1.0, pureHue);
		p.fillRect(svR, satGrad);
		QLinearGradient valGrad(0, svR.top(), 0, svR.bottom());
		valGrad.setColorAt(0.0, QColor(0, 0, 0, 0));
		valGrad.setColorAt(1.0, Qt::black);
		p.fillRect(svR, valGrad);
		p.restore();

		// SV cursor
		const auto cx = svR.left() + _sat * svR.width();
		const auto cy = svR.top() + (1.0 - _val) * svR.height();
		p.setPen(QPen(Qt::white, style::ConvertScale(2.5)));
		p.setBrush(color());
		p.drawEllipse(QPointF(cx, cy), style::ConvertScale(8), style::ConvertScale(8));

		// Hue slider bar
		p.save();
		QPainterPath hClip;
		hClip.addRoundedRect(hueR, hueR.height() / 2., hueR.height() / 2.);
		p.setClipPath(hClip);
		QLinearGradient hGrad(hueR.left(), 0, hueR.right(), 0);
		for (auto i = 0; i <= 6; ++i) {
			hGrad.setColorAt(i / 6., QColor::fromHsvF(float((i % 6) / 6.), 1.f, 1.f));
		}
		p.fillRect(hueR, hGrad);
		p.restore();

		// Hue thumb
		const auto hx = hueR.left() + _hue * hueR.width();
		const auto hy = hueR.center().y();
		p.setPen(QPen(Qt::white, style::ConvertScale(2.5)));
		p.setBrush(pureHue);
		p.drawEllipse(QPointF(hx, hy), style::ConvertScale(9), style::ConvertScale(9));
	}

	void mousePressEvent(QMouseEvent *e) override {
		if (hueRect().adjusted(0, -6, 0, 6).contains(e->pos())) {
			_drag = Drag::Hue;
		} else {
			_drag = Drag::SV;
		}
		updateFromPos(e->pos());
	}

	void mouseMoveEvent(QMouseEvent *e) override {
		if (_drag != Drag::None) {
			updateFromPos(e->pos());
		}
	}

	void mouseReleaseEvent(QMouseEvent *e) override {
		_drag = Drag::None;
	}

private:
	enum class Drag { None, SV, Hue };

	QRect svRect() const {
		return QRect(0, 0, width(), std::max(height() - style::ConvertScale(36), 40));
	}

	QRect hueRect() const {
		const auto y = height() - style::ConvertScale(22);
		return QRect(0, y, width(), style::ConvertScale(18));
	}

	void updateFromPos(const QPoint &pt) {
		if (_drag == Drag::Hue) {
			const auto r = hueRect();
			_hue = std::clamp(double(pt.x() - r.left()) / std::max(r.width(), 1), 0.0, 1.0);
		} else if (_drag == Drag::SV) {
			const auto r = svRect();
			_sat = std::clamp(double(pt.x() - r.left()) / std::max(r.width(), 1), 0.0, 1.0);
			_val = 1.0 - std::clamp(double(pt.y() - r.top()) / std::max(r.height(), 1), 0.0, 1.0);
		}
		update();
		if (_onChanged) {
			_onChanged(color());
		}
	}

	double _hue = 0.72;
	double _sat = 0.5;
	double _val = 0.85;
	Drag _drag = Drag::None;
	Fn<void(const QColor&)> _onChanged;
};

void ShowAccentColorBox(
		not_null<Window::SessionController*> controller,
		Fn<void(uint32)> onApplied) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Цвет акцента"_q, u"Accent color"_q)));
		const auto picker = box->addRow(
			object_ptr<PgAccentPickerWidget>(box, CurrentConfig().m3SeedColor),
			style::margins(8, 0, 8, 4));
		const auto hexBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(Tr(u"Своя палитра (HEX)"_q, u"Custom palette (HEX)"_q)),
			st::settingsButtonNoIcon);
		hexBtn->setClickedCallback([=] {
			controller->show(Box([=](not_null<Ui::GenericBox*> hexBox) {
				hexBox->setTitle(rpl::single(Tr(u"Своя палитра (HEX)"_q, u"Custom palette (HEX)"_q)));
				const auto initial = QColor::fromRgba(picker->selectedColor());
				const auto hsv = hexBox->addRow(
					object_ptr<PgHsvColorPickerWidget>(hexBox, initial),
					style::margins(16, 4, 16, 10));
				const auto curHex = QString::fromLatin1("#%1")
					.arg(picker->selectedColor() & 0xFFFFFF, 6, 16, QLatin1Char('0'))
					.toUpper();
				const auto input = hexBox->addRow(object_ptr<Ui::InputField>(
					hexBox,
					st::defaultInputField,
					rpl::single(u"#RRGGBB"_q),
					curHex));
				const auto syncing = std::make_shared<bool>(false);
				hsv->setChangedCallback([=](const QColor &c) {
					if (*syncing) return;
					*syncing = true;
					const auto h = QString::fromLatin1("#%1")
						.arg(c.rgba() & 0xFFFFFF, 6, 16, QLatin1Char('0'))
						.toUpper();
					input->setText(h);
					*syncing = false;
				});
				input->changes() | rpl::on_next([=] {
					if (*syncing) return;
					const auto c = QColor(input->getLastText().trimmed());
					if (c.isValid()) {
						*syncing = true;
						hsv->setColor(c);
						*syncing = false;
					}
				}, hexBox->lifetime());
				hexBox->addButton(rpl::single(Tr(u"Выбрать"_q, u"Select"_q)), [=] {
					const auto c = QColor(input->getLastText().trimmed());
					const auto finalColor = c.isValid() ? c : hsv->color();
					picker->setSelectedColor(finalColor.rgba());
					hexBox->closeBox();
				});
				hexBox->addButton(tr::lng_cancel(), [=] { hexBox->closeBox(); });
			}));
		});
		box->addButton(rpl::single(Tr(u"Применить"_q, u"Apply"_q)), [=] {
			const auto c = picker->selectedColor();
			box->closeBox();
			onApplied(c);
		});
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

QString AvatarShapeName(AvatarShape s) {
	switch (s) {
	case AvatarShape::Circle: return Tr(u"Круг"_q, u"Circle"_q);
	case AvatarShape::Squircle: return Tr(u"Сквиркл"_q, u"Squircle"_q);
	case AvatarShape::Cookie: return Tr(u"Печенье"_q, u"Cookie"_q);
	case AvatarShape::Sunflower: return Tr(u"Цветок"_q, u"Sunflower"_q);
	case AvatarShape::Clover: return Tr(u"Клевер"_q, u"Clover"_q);
	case AvatarShape::Hexagon: return Tr(u"Шестиугольник"_q, u"Hexagon"_q);
	case AvatarShape::Custom: return Tr(u"Свой радиус"_q, u"Custom radius"_q);
	}
	return Tr(u"Круг"_q, u"Circle"_q);
}

void ShowAvatarShapeBox(
		not_null<Window::SessionController*> controller,
		Fn<void()> onChanged) {
	class BoxAvatarPreview final : public Ui::RpWidget {
	public:
		explicit BoxAvatarPreview(QWidget *parent) : RpWidget(parent) {
			resize(parent->width(), style::ConvertScale(88));
		}
	protected:
		void paintEvent(QPaintEvent *e) override {
			QPainter p(this);
			PainterHighQualityEnabler hq(p);
			const auto size = style::ConvertScale(64);
			const auto rect = QRect((width() - size) / 2, (height() - size) / 2, size, size);
			const auto &cfg = CurrentConfig();
			const auto path = AvatarShapePath(QRectF(rect), cfg.avatarShape, cfg.avatarCornerRadius);
			p.save();
			p.setClipPath(path);
			const auto &roles = CurrentM3Roles();
			QLinearGradient grad(rect.topLeft(), rect.bottomRight());
			grad.setColorAt(0.0, roles.primary.isValid() ? roles.primary : QColor(0x67, 0x50, 0xA4));
			grad.setColorAt(1.0, roles.tertiary.isValid() ? roles.tertiary : QColor(0x7D, 0x52, 0x60));
			p.fillRect(rect, grad);
			p.setFont(st::semiboldFont->f);
			p.setPen(QColor(0xFF, 0xFF, 0xFF));
			p.drawText(rect, Qt::AlignCenter, u"PG"_q);
			p.restore();
		}
	};
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Форма аватарок Material 3"_q, u"Material 3 Avatar Shape"_q)));
		auto &cfg = CurrentConfig();
		const auto preview = box->addRow(object_ptr<BoxAvatarPreview>(box));
		const auto group = std::make_shared<Ui::RadioenumGroup<AvatarShape>>(cfg.avatarShape);
		const auto addRadio = [&](AvatarShape val, const QString &label) {
			box->addRow(
				object_ptr<Ui::Radioenum<AvatarShape>>(box, group, val, label, st::defaultBoxCheckbox),
				style::margins(16, 3, 16, 3));
		};
		addRadio(AvatarShape::Circle, Tr(u"Круг (Circle)"_q, u"Circle"_q));
		addRadio(AvatarShape::Squircle, Tr(u"Сквиркл (Squircle)"_q, u"Squircle"_q));
		addRadio(AvatarShape::Cookie, Tr(u"Печенье (Cookie M3)"_q, u"Cookie (M3)"_q));
		addRadio(AvatarShape::Sunflower, Tr(u"Цветок (Sunflower M3)"_q, u"Sunflower (M3)"_q));
		addRadio(AvatarShape::Clover, Tr(u"Клевер (Clover M3)"_q, u"Clover (M3)"_q));
		addRadio(AvatarShape::Hexagon, Tr(u"Шестиугольник (Hexagon M3)"_q, u"Hexagon (M3)"_q));
		addRadio(AvatarShape::Custom, Tr(u"Свой радиус (Кастом)"_q, u"Custom radius"_q));

		const auto radiusSlider = box->addRow(
			object_ptr<Ui::SettingsSlider>(box, st::settingsSlider),
			style::margins(16, 8, 16, 4));
		radiusSlider->addSection("10%");
		radiusSlider->addSection("20%");
		radiusSlider->addSection("30%");
		radiusSlider->addSection("40%");
		radiusSlider->addSection("50%");
		radiusSlider->setActiveSectionFast(std::clamp((cfg.avatarCornerRadius - 10) / 10, 0, 4));

		const auto singleCorner = box->addRow(
			object_ptr<Ui::Checkbox>(box, Tr(u"Скруглять только один угол"_q, u"Round single corner only"_q), cfg.singleCornerRadius, st::defaultBoxCheckbox),
			style::margins(16, 6, 16, 6));

		const auto syncEnabled = [=] {
			const auto isCustom = (CurrentConfig().avatarShape == AvatarShape::Custom);
			radiusSlider->setDisabled(!isCustom);
			singleCorner->setDisabled(!isCustom);
		};
		syncEnabled();

		group->setChangedCallback([=](AvatarShape val) {
			CurrentConfig().avatarShape = val;
			SaveConfig();
			syncEnabled();
			preview->update();
			IncrementAvatarShapeVersion();
			onChanged();
		});
		radiusSlider->sectionActivated() | rpl::on_next([=](int section) {
			CurrentConfig().avatarCornerRadius = (section + 1) * 10;
			SaveConfig();
			preview->update();
			IncrementAvatarShapeVersion();
			onChanged();
		}, box->lifetime());
		singleCorner->checkedChanges() | rpl::on_next([=](bool checked) {
			CurrentConfig().singleCornerRadius = checked;
			SaveConfig();
			preview->update();
			IncrementAvatarShapeVersion();
			onChanged();
		}, box->lifetime());

		box->addButton(tr::lng_close(), [=] { box->closeBox(); });
	}));
}

void ShowChoiceBox(
		not_null<Window::SessionController*> controller,
		QString title,
		std::vector<QString> options,
		int currentIndex,
		Fn<void(int)> onSelected) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(title));
		const auto group = std::make_shared<Ui::RadioenumGroup<int>>(currentIndex);
		for (auto i = 0; i != int(options.size()); ++i) {
			box->addRow(
				object_ptr<Ui::Radioenum<int>>(
					box,
					group,
					i,
					options[i],
					st::defaultBoxCheckbox));
		}
		group->setChangedCallback([=](int idx) {
			box->closeBox();
			onSelected(idx);
		});
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

void PgPaintIconFit(
		QPainter &p,
		const style::icon &icon,
		const QRect &target,
		const QColor &color) {
	const auto w = icon.width();
	const auto h = icon.height();
	if (!w || !h || target.isEmpty()) {
		return;
	}
	const auto scale = std::min(
		float64(target.width()) / w,
		float64(target.height()) / h);
	p.save();
	p.translate(target.center());
	p.scale(scale, scale);
	icon.paint(p, -w / 2, -h / 2, w, color);
	p.restore();
}

class PgHubRow final : public Ui::RippleButton {
public:
	PgHubRow(
		QWidget *parent,
		const style::icon &icon,
		QString title,
		QString subtitle,
		QString value = QString(),
		int lobes = 12)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _icon(&icon)
	, _title(std::move(title))
	, _subtitle(std::move(subtitle))
	, _value(std::move(value))
	, _lobes(lobes) {
		resize(100, style::ConvertScale(_subtitle.isEmpty() ? 54 : 66));
		setCursor(style::cur_pointer);
		setAccessibleName(_title);
	}

	void setValue(const QString &value) {
		if (_value != value) {
			_value = value;
			update();
		}
	}

	void setSegmentPosition(bool isFirst, bool isLast) {
		if (_isFirst != isFirst || _isLast != isLast) {
			_isFirst = isFirst;
			_isLast = isLast;
			update();
		}
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto rTop = double(style::ConvertScale(_isFirst ? 18 : 5));
		const auto rBot = double(style::ConvertScale(_isLast ? 18 : 5));
		const auto rr = QRectF(rect()).adjusted(0.0, 0.0, 0.0, 0.0);
		QPainterPath cardPath;
		cardPath.moveTo(rr.left() + rTop, rr.top());
		cardPath.lineTo(rr.right() - rTop, rr.top());
		cardPath.quadTo(rr.topRight(), QPointF(rr.right(), rr.top() + rTop));
		cardPath.lineTo(rr.right(), rr.bottom() - rBot);
		cardPath.quadTo(rr.bottomRight(), QPointF(rr.right() - rBot, rr.bottom()));
		cardPath.lineTo(rr.left() + rBot, rr.bottom());
		cardPath.quadTo(rr.bottomLeft(), QPointF(rr.left(), rr.bottom() - rBot));
		cardPath.lineTo(rr.left(), rr.top() + rTop);
		cardPath.quadTo(rr.topLeft(), QPointF(rr.left() + rTop, rr.top()));
		cardPath.closeSubpath();

		p.setPen(Qt::NoPen);
		p.setBrush(PgCardBg(isOver() && isEnabled()));
		p.drawPath(cardPath);

		p.save();
		p.setClipPath(cardPath);
		auto ripple = PgAlpha(roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);
		p.restore();

		const auto pad = style::ConvertScale(16);
		const auto badgeSize = style::ConvertScale(38);
		const auto badgeRect = QRect(pad, (height() - badgeSize) / 2, badgeSize, badgeSize);
		const auto badgeBg = Ui::BlendColors(PgCardBg(), roles.primaryContainer, 0.85);
		PgPaintScallopedBadge(p, badgeRect, badgeBg, _lobes);
		const auto iconSize = style::ConvertScale(19);
		PgPaintIconFit(
			p,
			*_icon,
			QRect(badgeRect.center().x() - iconSize / 2, badgeRect.center().y() - iconSize / 2, iconSize, iconSize),
			roles.onPrimaryContainer);

		const auto gap = style::ConvertScale(12);
		const auto rightPad = style::ConvertScale(16);
		const auto left = pad + badgeSize + gap;
		auto right = width() - rightPad;

		if (!_value.isEmpty()) {
			auto vFont = st::semiboldFont->f;
			vFont.setPixelSize(std::max(style::ConvertScale(12), 1));
			const auto vFm = QFontMetrics(vFont);
			const auto vW = vFm.horizontalAdvance(_value);
			p.setFont(vFont);
			p.setPen(roles.primary);
			p.drawText(QRect(right - vW, 0, vW, height()), Qt::AlignRight | Qt::AlignVCenter, _value);
			right -= vW + gap;
		}

		const auto available = std::max(right - left, 10);
		auto tFont = st::semiboldFont->f;
		tFont.setPixelSize(std::max(style::ConvertScale(15), 1));
		const auto tFm = QFontMetrics(tFont);
		if (_subtitle.isEmpty()) {
			p.setFont(tFont);
			p.setPen(roles.onSurface);
			p.drawText(QRect(left, 0, available, height()), Qt::AlignLeft | Qt::AlignVCenter, tFm.elidedText(_title, Qt::ElideRight, available));
		} else {
			auto sFont = st::normalFont->f;
			sFont.setPixelSize(std::max(style::ConvertScale(12), 1));
			const auto sFm = QFontMetrics(sFont);
			const auto total = tFm.height() + style::ConvertScale(2) + sFm.height();
			const auto top = (height() - total) / 2;
			p.setFont(tFont);
			p.setPen(roles.onSurface);
			p.drawText(QRect(left, top, available, tFm.height()), Qt::AlignLeft | Qt::AlignVCenter, tFm.elidedText(_title, Qt::ElideRight, available));
			p.setFont(sFont);
			p.setPen(roles.onSurfaceVariant);
			p.drawText(QRect(left, top + tFm.height() + style::ConvertScale(2), available, sFm.height()), Qt::AlignLeft | Qt::AlignVCenter, sFm.elidedText(_subtitle, Qt::ElideRight, available));
		}
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(size(), style::ConvertScale(16));
	}

private:
	const style::icon *_icon = nullptr;
	QString _title;
	QString _subtitle;
	QString _value;
	int _lobes = 12;
	bool _isFirst = true;
	bool _isLast = true;
};

class PgCardGroup final : public Ui::VerticalLayout {
public:
	PgCardGroup(QWidget *parent, QString header)
	: VerticalLayout(parent)
	, _header(std::move(header)) {
		if (!_header.isEmpty()) {
			const auto hdr = add(object_ptr<Ui::RpWidget>(this));
			hdr->resize(100, style::ConvertScale(32));
			hdr->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(hdr);
				const auto &roles = CurrentM3Roles();
				auto font = st::semiboldFont->f;
				font.setPixelSize(std::max(style::ConvertScale(13), 1));
				p.setFont(font);
				p.setPen(roles.primary);
				const auto left = style::ConvertScale(8);
				p.drawText(QRect(left, style::ConvertScale(6), hdr->width() - 2 * left, hdr->height() - style::ConvertScale(6)), Qt::AlignLeft | Qt::AlignVCenter, _header);
			}, hdr->lifetime());
		}
	}

	PgHubRow *addRow(
			const style::icon &icon,
			QString title,
			QString subtitle,
			QString value,
			Fn<void()> onClick,
			int lobes = 12) {
		const auto gap = _rows.empty() ? 0 : style::ConvertScale(3);
		const auto row = add(
			object_ptr<PgHubRow>(this, icon, std::move(title), std::move(subtitle), std::move(value), lobes),
			QMargins(0, gap, 0, 0));
		row->setClickedCallback(std::move(onClick));
		_rows.push_back(row);
		return row;
	}

	void finish() {
		const auto n = int(_rows.size());
		for (auto i = 0; i < n; ++i) {
			_rows[i]->setSegmentPosition(i == 0, i == n - 1);
		}
	}

private:
	QString _header;
	std::vector<PgHubRow*> _rows;
};

// ------------------ Top Hero Card (Android PixelGram style) ------------------
class PixelGramHeaderWidget : public Ui::RpWidget {
public:
	PixelGramHeaderWidget(QWidget *parent) : RpWidget(parent) {
		resize(parent->width(), style::ConvertScale(124));
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);

		const auto &roles = CurrentM3Roles();
		const auto radius = style::ConvertScale(24);
		const auto cardBg = Ui::BlendColors(PgCardBg(), roles.primaryContainer, 0.72);
		p.setPen(QPen(PgCardBorder(), 1.));
		p.setBrush(cardBg);
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);

		const auto pad = style::ConvertScale(16);
		const auto logoSize = style::ConvertScale(54);
		const auto logoRect = QRect(width() - pad - logoSize, pad, logoSize, logoSize);
		// Adaptive accent-colored rounded squircle with traced PixelGram wavy plane logo
		p.setPen(Qt::NoPen);
		p.setBrush(roles.primary);
		p.drawRoundedRect(logoRect, style::ConvertScale(16), style::ConvertScale(16));
		{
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
			const auto s = logoSize / 100.;
			const auto ox = double(logoRect.x());
			const auto oy = double(logoRect.y());
			auto pt = [&](int i) {
				const auto &c = kPts[(i + kN) % kN];
				return QPointF(ox + c[0] * s, oy + c[1] * s);
			};
			QPainterPath plane;
			const auto startMid = (pt(kN - 1) + pt(0)) * 0.5;
			plane.moveTo(startMid);
			for (auto i = 0; i != kN; ++i) {
				const auto p0 = pt(i);
				const auto p1 = pt(i + 1);
				plane.quadTo(p0, (p0 + p1) * 0.5);
			}
			plane.closeSubpath();
			p.setPen(Qt::NoPen);
			p.setBrush(roles.onPrimary);
			p.drawPath(plane);
		}

		// Title
		auto titleFont = st::semiboldFont->f;
		titleFont.setPixelSize(std::max(style::ConvertScale(20), 1));
		p.setFont(titleFont);
		p.setPen(roles.onPrimaryContainer);
		p.drawText(QRect(pad, pad, width() - logoSize - 3 * pad, style::ConvertScale(26)), Qt::AlignLeft | Qt::AlignVCenter, u"PixelGram"_q);

		// Subtitle
		const auto &cfg = CurrentConfig();
		const auto ghostCount = cfg.activeGhostCount();
		const auto archiveCount = GetSpyArchiveCount();
		auto subFont = st::normalFont->f;
		subFont.setPixelSize(std::max(style::ConvertScale(13), 1));
		p.setFont(subFont);
		p.setPen(PgAlpha(roles.onPrimaryContainer, 0xCC));
		const auto sub = Tr(
			u"Призрак: %1/5  •  Архив удалённых: %2"_q,
			u"Ghost: %1/5  •  Deleted archive: %2"_q).arg(ghostCount).arg(archiveCount);
		p.drawText(QRect(pad, pad + style::ConvertScale(28), width() - logoSize - 3 * pad, style::ConvertScale(20)), Qt::AlignLeft | Qt::AlignVCenter, sub);

		// Status pills
		const auto allMat = !cfg.classicTelegramSettings
			&& cfg.materialChatList
			&& cfg.materialChats
			&& cfg.materialProfile
			&& cfg.materialSidebar
			&& cfg.materialQrCode
			&& cfg.materialPalette;
		const auto allClassic = cfg.classicTelegramSettings
			&& !cfg.materialChatList
			&& !cfg.materialChats
			&& !cfg.materialProfile
			&& !cfg.materialSidebar
			&& !cfg.materialQrCode
			&& !cfg.materialPalette;
		const QString pills[] = {
			cfg.wsProxyEnabled ? Tr(u"Прокси Вкл"_q, u"Proxy On"_q) : Tr(u"Прокси Выкл"_q, u"Proxy Off"_q),
			cfg.antiDelete ? Tr(u"Анти-удал. Вкл"_q, u"Anti-Delete On"_q) : Tr(u"Анти-удал. Выкл"_q, u"Anti-Delete Off"_q),
			allMat ? u"Material 3"_q : (allClassic ? u"Classic UI"_q : Tr(u"Свой UI"_q, u"Custom UI"_q)),
		};
		auto px = pad;
		const auto py = height() - pad - style::ConvertScale(26);
		const auto ph = style::ConvertScale(26);
		auto pillFont = st::semiboldFont->f;
		pillFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		p.setFont(pillFont);
		const auto pillFm = QFontMetrics(pillFont);
		for (const auto &text : pills) {
			const auto tw = pillFm.horizontalAdvance(text);
			const auto pw = tw + style::ConvertScale(18);
			if (px + pw > width() - pad) break;
			const auto pillRect = QRect(px, py, pw, ph);
			p.setPen(Qt::NoPen);
			p.setBrush(PgAlpha(roles.surface, 0xCC));
			p.drawRoundedRect(pillRect, ph / 2., ph / 2.);
			p.setPen(roles.onSurface);
			p.drawText(pillRect, Qt::AlignCenter, text);
			px += pw + style::ConvertScale(8);
		}
	}
};

void ShowConfigsBox(not_null<Window::SessionController*> controller) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Конфиги и сброс"_q, u"Configs & Reset"_q)));
		box->addRow(object_ptr<Ui::FlatLabel>(
			box,
			rpl::single(Tr(
				u"Экспортируйте или импортируйте все настройки PixelGram в формате JSON через буфер обмена."_q,
				u"Export or import all PixelGram settings as JSON via clipboard."_q)),
			st::boxLabel));
		Ui::AddSkip(box->verticalLayout(), 8);

		const auto exportBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(Tr(u"Экспортировать конфиг в буфер обмена"_q, u"Export config to clipboard"_q)),
			st::settingsButton,
			{ &st::menuIconCopy });
		exportBtn->setClickedCallback([=] {
			const auto json = ExportConfigJson();
			if (auto cb = QGuiApplication::clipboard()) {
				cb->setText(json);
			}
			controller->showToast(Tr(u"Конфиг PixelGram скопирован в буфер"_q, u"PixelGram config copied to clipboard"_q));
		});

		const auto importBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(Tr(u"Импортировать конфиг из буфера обмена"_q, u"Import config from clipboard"_q)),
			st::settingsButton,
			{ &st::menuIconRestore });
		importBtn->setClickedCallback([=] {
			const auto cb = QGuiApplication::clipboard();
			const auto json = cb ? cb->text() : QString();
			const auto applyImport = [=] {
				if (ImportConfigJson(json)) {
					ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
					controller->showToast(Tr(u"Конфиг успешно импортирован"_q, u"Config imported successfully"_q));
					box->closeBox();
				} else {
					controller->showToast(Tr(u"Некорректный или слишком большой JSON-конфиг"_q, u"Invalid or oversized JSON config"_q));
				}
			};
			const auto secChanges = DetectSecuritySensitiveConfigChanges(json);
			if (!secChanges.isEmpty()) {
				const auto msg = Tr(
					u"Импортируемый конфиг изменяет параметры безопасности:\n• "_q,
					u"Imported config modifies security settings:\n• "_q)
					+ secChanges.join(u"\n• "_q)
					+ Tr(u"\n\nПродолжить импорт?"_q, u"\n\nContinue import?"_q);
				controller->show(Ui::MakeConfirmBox({
					.text = rpl::single(msg),
					.confirmed = [=](Fn<void()> close) {
						close();
						applyImport();
					},
					.confirmText = rpl::single(Tr(u"Импортировать"_q, u"Import"_q)),
				}));
				return;
			}
			applyImport();
		});

		const auto resetBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(Tr(u"Сбросить настройки по умолчанию"_q, u"Reset settings to defaults"_q)),
			st::settingsAttentionButtonWithIcon,
			{ &st::menuIconDelete });
		resetBtn->setClickedCallback([=] {
			controller->show(Ui::MakeConfirmBox({
				.text = rpl::single(Tr(
					u"Сбросить все настройки PixelGram к значениям по умолчанию?"_q,
					u"Reset all PixelGram settings to defaults?"_q)),
				.confirmed = [=](Fn<void()> close) {
					ResetConfigToDefaults();
					ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
					controller->showToast(Tr(u"Настройки сброшены"_q, u"Settings reset"_q));
					close();
					box->closeBox();
				},
				.confirmText = rpl::single(Tr(u"Сбросить"_q, u"Reset"_q)),
			}));
		});

		box->addButton(tr::lng_close(), [=] { box->closeBox(); });
	}));
}

// ============================================================================
// 2c. Subpage: Deleted Messages Archive (chat-style scrollable viewer)
// ============================================================================
class PgArchiveBubble final : public Ui::RippleButton {
public:
	PgArchiveBubble(
		QWidget *parent,
		QString header,
		QString timestamp,
		QString text)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _header(std::move(header))
	, _timestamp(std::move(timestamp))
	, _text(std::move(text)) {
		setCursor(style::cur_pointer);
		setAccessibleName(_text);
	}

	int resizeGetHeight(int newWidth) override {
		const auto padH = style::ConvertScale(14);
		const auto padV = style::ConvertScale(10);
		const auto avail = std::max(newWidth - 2 * padH, 40);
		auto textFont = st::normalFont->f;
		textFont.setPixelSize(std::max(style::ConvertScale(14), 1));
		const auto fm = QFontMetrics(textFont);
		const auto textRect = fm.boundingRect(QRect(0, 0, avail, 10000), Qt::TextWordWrap, _text);
		return padV + style::ConvertScale(20) + style::ConvertScale(4) + textRect.height() + padV;
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto rad = style::ConvertScale(18);
		p.setPen(QPen(PgCardBorder(), 1.));
		p.setBrush(PgCardBg(isOver()));
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), rad, rad);
		auto ripple = PgAlpha(roles.onSurface, 22);
		paintRipple(p, 0, 0, &ripple);

		const auto padH = style::ConvertScale(14);
		const auto padV = style::ConvertScale(10);
		const auto avail = std::max(width() - 2 * padH, 40);

		auto timeFont = st::normalFont->f;
		timeFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		const auto timeFm = QFontMetrics(timeFont);
		const auto timeW = timeFm.horizontalAdvance(_timestamp);

		auto hdrFont = st::semiboldFont->f;
		hdrFont.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto hdrFm = QFontMetrics(hdrFont);
		const auto hdrW = std::max(avail - timeW - style::ConvertScale(8), 20);
		p.setFont(hdrFont);
		p.setPen(roles.primary);
		p.drawText(QRect(padH, padV, hdrW, style::ConvertScale(18)), Qt::AlignLeft | Qt::AlignVCenter, hdrFm.elidedText(_header, Qt::ElideRight, hdrW));

		p.setFont(timeFont);
		p.setPen(roles.onSurfaceVariant);
		p.drawText(QRect(width() - padH - timeW, padV, timeW, style::ConvertScale(18)), Qt::AlignRight | Qt::AlignVCenter, _timestamp);

		auto textFont = st::normalFont->f;
		textFont.setPixelSize(std::max(style::ConvertScale(14), 1));
		p.setFont(textFont);
		p.setPen(roles.onSurface);
		p.drawText(
			QRect(padH, padV + style::ConvertScale(22), avail, height() - padV * 2 - style::ConvertScale(22)),
			Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap,
			_text);
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(size(), style::ConvertScale(18));
	}

private:
	QString _header;
	QString _timestamp;
	QString _text;
};

class PgFilterChip final : public Ui::RippleButton {
public:
	PgFilterChip(QWidget *parent, QString text, bool active)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _text(std::move(text))
	, _active(active) {
		setCursor(style::cur_pointer);
		auto font = st::semiboldFont->f;
		font.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto w = QFontMetrics(font).horizontalAdvance(_text) + style::ConvertScale(24);
		resize(w, style::ConvertScale(32));
	}

	void setActive(bool active) {
		if (_active != active) {
			_active = active;
			update();
		}
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto rad = height() / 2.;
		p.setPen(_active ? QPen(Qt::NoPen) : QPen(PgCardBorder(), 1.));
		p.setBrush(_active ? roles.primaryContainer : PgCardBg(isOver()));
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), rad, rad);
		auto ripple = PgAlpha(_active ? roles.onPrimaryContainer : roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);
		auto font = st::semiboldFont->f;
		font.setPixelSize(std::max(style::ConvertScale(12), 1));
		p.setFont(font);
		p.setPen(_active ? roles.onPrimaryContainer : roles.onSurfaceVariant);
		p.drawText(rect(), Qt::AlignCenter, _text);
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(size(), height() / 2);
	}

private:
	QString _text;
	bool _active = false;
};

uint64 gArchivePeerFilterId = 0;
QString gArchivePeerFilterTitle;

class PixelGramSpyArchiveSection final : public Section<PixelGramSpyArchiveSection> {
public:
	PixelGramSpyArchiveSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller)
	, _peerFilterId(gArchivePeerFilterId)
	, _peerFilterTitle(gArchivePeerFilterTitle) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		if (_peerFilterId != 0 && !_peerFilterTitle.isEmpty()) {
			return rpl::single(Tr(u"Удалёнки • "_q, u"Deleted • "_q) + _peerFilterTitle);
		}
		return rpl::single(Tr(u"Архив удалённых (%1)"_q, u"Deleted archive (%1)"_q).arg(GetSpyArchiveCount()));
	}

private:
	const uint64 _peerFilterId = 0;
	const QString _peerFilterTitle;

	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		const auto isMaterial = !CurrentConfig().classicTelegramSettings;
		if (isMaterial) {
			content->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(content);
				p.fillRect(content->rect(), PgPageBg());
			}, content->lifetime());
		}

		const auto margin = style::margins(
			style::ConvertScale(12),
			style::ConvertScale(4),
			style::ConvertScale(12),
			style::ConvertScale(4));

		const auto search = content->add(
			object_ptr<Ui::InputField>(
				content,
				st::defaultInputField,
				rpl::single(Tr(u"Поиск по тексту или чату…"_q, u"Search text or chat…"_q))),
			style::margins(style::ConvertScale(16), style::ConvertScale(8), style::ConvertScale(16), style::ConvertScale(6)));

		// Filter pills row
		const auto filterIndex = std::make_shared<int>(0);
		const auto filterBar = content->add(
			object_ptr<Ui::RpWidget>(content),
			style::margins(style::ConvertScale(12), style::ConvertScale(2), style::ConvertScale(12), style::ConvertScale(6)));
		filterBar->resize(100, style::ConvertScale(36));
		const QString chipLabels[] = {
			Tr(u"Все"_q, u"All"_q),
			Tr(u"Удалённые"_q, u"Deleted"_q),
			Tr(u"Изменённые"_q, u"Edited"_q),
			u"TTL"_q,
		};
		auto chips = std::make_shared<std::vector<PgFilterChip*>>();
		auto chipX = 0;
		for (auto i = 0; i != 4; ++i) {
			const auto chip = Ui::CreateChild<PgFilterChip>(filterBar, chipLabels[i], i == 0);
			chip->move(chipX, style::ConvertScale(2));
			chip->show();
			chipX += chip->width() + style::ConvertScale(6);
			chips->push_back(chip);
		}

		const auto menuHolder = content->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		const auto listWrap = content->add(object_ptr<Ui::VerticalLayout>(content));
		const auto rebuild = std::make_shared<Fn<void()>>();
		*rebuild = [=] {
			while (listWrap->count() > 0) {
				delete listWrap->widgetAt(0);
			}
			const auto entries = GetSpyArchiveEntries();
			const auto q = search->getLastText().trimmed().toLower();
			const auto fIdx = *filterIndex;
			auto shown = 0;
			for (const auto &e : entries) {
				if (_peerFilterId != 0 && e.peerId != _peerFilterId) continue;
				if (fIdx == 1 && e.kind != SpyEntryKind::Deleted) continue;
				if (fIdx == 2 && e.kind != SpyEntryKind::Edited) continue;
				if (fIdx == 3 && e.kind != SpyEntryKind::Ttl) continue;

				const auto text = e.text.isEmpty() ? Tr(u"[Пусто]"_q, u"[Empty]"_q) : e.text;
				const auto peer = e.peerTitle.isEmpty() ? Tr(u"Чат"_q, u"Chat"_q) : e.peerTitle;
				if (!q.isEmpty()
					&& !text.toLower().contains(q)
					&& !peer.toLower().contains(q)
					&& !e.senderName.toLower().contains(q)) {
					continue;
				}
				const auto dt = QDateTime::fromSecsSinceEpoch(e.deletedAt).toString(u"dd.MM HH:mm"_q);
				const auto kindTag = (e.kind == SpyEntryKind::Edited)
					? Tr(u"изменено"_q, u"edited"_q)
					: (e.kind == SpyEntryKind::Ttl)
					? u"TTL"_q
					: Tr(u"удалено"_q, u"deleted"_q);
				const auto hdr = ((!e.senderName.isEmpty() && e.senderName != peer)
					? (peer + u" • "_q + e.senderName)
					: peer) + u" • "_q + kindTag;
				const auto bubble = listWrap->add(
					object_ptr<PgArchiveBubble>(listWrap, hdr, dt, text),
					margin);
				const auto entryCopy = e;
				bubble->setClickedCallback([=] {
					*menuHolder = base::make_unique_q<Ui::PopupMenu>(bubble, st::popupMenuWithIcons);
					if (entryCopy.peerId != 0) {
						(*menuHolder)->addAction(Tr(u"Показать в чате"_q, u"Show in chat"_q), [=] {
							controller()->showPeerHistory(
								PeerId(entryCopy.peerId),
								{},
								MsgId(entryCopy.msgId));
						}, &st::menuIconShowInChat);
					}
					(*menuHolder)->addAction(Tr(u"Переслать"_q, u"Forward"_q), [=] {
						FastShareLink(controller(), text);
					}, &st::menuIconForward);
					(*menuHolder)->addAction(Tr(u"Копировать текст"_q, u"Copy text"_q), [=] {
						if (auto cb = QGuiApplication::clipboard()) {
							cb->setText(text);
						}
						controller()->showToast(Tr(u"Текст скопирован"_q, u"Text copied"_q));
					}, &st::menuIconCopy);
					(*menuHolder)->addAction(Tr(u"Сведения"_q, u"Details"_q), [=] {
						controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
							box->setTitle(rpl::single(Tr(u"Сведения о сообщении"_q, u"Message details"_q)));
							const auto info = Tr(
								u"Чат: %1\nPeer ID: %2\nMsg ID: %3\nОтправитель: %4\nТип: %5\nВремя: %6\n\n%7"_q,
								u"Chat: %1\nPeer ID: %2\nMsg ID: %3\nSender: %4\nType: %5\nTime: %6\n\n%7"_q)
								.arg(peer)
								.arg(entryCopy.peerId)
								.arg(entryCopy.msgId)
								.arg(entryCopy.senderName.isEmpty() ? u"—"_q : entryCopy.senderName)
								.arg(kindTag)
								.arg(QDateTime::fromSecsSinceEpoch(entryCopy.deletedAt).toString(u"dd.MM.yyyy HH:mm:ss"_q))
								.arg(text);
							box->addRow(object_ptr<Ui::FlatLabel>(box, rpl::single(info), st::boxLabel));
							box->addButton(tr::lng_close(), [=] { box->closeBox(); });
						}));
					}, &st::menuIconInfo);
					(*menuHolder)->addSeparator();
					(*menuHolder)->addAction(Tr(u"Удалить из базы"_q, u"Delete from archive"_q), [=] {
						RemoveSpyArchiveEntry(entryCopy.peerId, entryCopy.msgId, entryCopy.deletedAt);
						controller()->showToast(Tr(u"Запись удалена из архива"_q, u"Removed from archive"_q));
						(*rebuild)();
					}, &st::menuIconDelete);
					(*menuHolder)->popup(QCursor::pos());
				});
				if (++shown >= 200) {
					break;
				}
			}
			if (shown == 0) {
				listWrap->add(
					object_ptr<Ui::FlatLabel>(
						listWrap,
						rpl::single(entries.empty()
							? Tr(u"Архив пока пуст. Включите «Анти-удаление сообщений»."_q, u"Archive is empty. Enable Anti-Delete messages."_q)
							: Tr(u"Ничего не найдено по выбранному фильтру."_q, u"No messages match this filter."_q)),
						st::boxDividerLabel),
					style::margins(style::ConvertScale(16), style::ConvertScale(20), style::ConvertScale(16), style::ConvertScale(20)));
			}
			Ui::AddSkip(listWrap, 12);
			listWrap->resizeToWidth(content->width());
			Ui::ResizeFitChild(this, content);
		};

		for (auto i = 0; i != 4; ++i) {
			(*chips)[i]->setClickedCallback([=] {
				*filterIndex = i;
				for (auto j = 0; j != 4; ++j) {
					(*chips)[j]->setActive(j == i);
				}
				(*rebuild)();
			});
		}

		search->changes() | rpl::on_next([=] {
			(*rebuild)();
		}, content->lifetime());

		(*rebuild)();
		Ui::ResizeFitChild(this, content);
	}
};

void ShowSpyArchiveBox(not_null<Window::SessionController*> controller) {
	gArchivePeerFilterId = 0;
	gArchivePeerFilterTitle.clear();
	controller->showSettings(PixelGramSpyArchiveId());
}

// ------------------ Live Avatar Shape Preview Widget ------------------
class LiveAvatarPreview : public Ui::RpWidget {
public:
	LiveAvatarPreview(QWidget *parent) : RpWidget(parent) {
		resize(parent->width(), style::ConvertScale(88));
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);

		const auto size = style::ConvertScale(64);
		const auto rect = QRect((width() - size) / 2, (height() - size) / 2, size, size);
		const auto &cfg = CurrentConfig();
		const auto path = AvatarShapePath(QRectF(rect), cfg.avatarShape, cfg.avatarCornerRadius);

		p.save();
		p.setClipPath(path);
		const auto &roles = CurrentM3Roles();
		QLinearGradient grad(rect.topLeft(), rect.bottomRight());
		grad.setColorAt(0.0, roles.primary.isValid() ? roles.primary : QColor(0x67, 0x50, 0xA4));
		grad.setColorAt(1.0, roles.tertiary.isValid() ? roles.tertiary : QColor(0x7D, 0x52, 0x60));
		p.fillRect(rect, grad);

		p.setFont(st::semiboldFont->f);
		p.setPen(QColor(0xFF, 0xFF, 0xFF));
		p.drawText(rect, Qt::AlignCenter, u"PG"_q);
		p.restore();
	}
};

// ------------------ Live Message Bubble Preview Widget ------------------
class LiveBubblePreview : public Ui::RpWidget {
public:
	LiveBubblePreview(QWidget *parent) : RpWidget(parent) {
		resize(parent->width(), 104);
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		QPainter p(this);
		PainterHighQualityEnabler hq(p);

		const auto &cfg = CurrentConfig();
		const auto radius = (cfg.messageBubbleRadius > 0) ? cfg.messageBubbleRadius : 16;
		const auto tailRadius = cfg.removeMessageTail ? radius : 2;

		const auto &roles = CurrentM3Roles();
		const auto inBg = roles.surfaceContainerHigh.isValid() ? roles.surfaceContainerHigh : QColor(0x2B, 0x29, 0x30);
		const auto inFg = roles.onSurface.isValid() ? roles.onSurface : QColor(0xE6, 0xE0, 0xE9);
		const auto outBg = roles.primary.isValid() ? roles.primary : QColor(0x67, 0x50, 0xA4);
		const auto outFg = roles.onPrimary.isValid() ? roles.onPrimary : QColor(0xFF, 0xFF, 0xFF);

		// Incoming bubble (left)
		{
			const QRect inRect(24, 10, 210, 36);
			QPainterPath inPath;
			if (cfg.removeMessageTail) {
				inPath.addRoundedRect(inRect, radius, radius);
			} else {
				inPath.moveTo(inRect.left() + radius, inRect.top());
				inPath.lineTo(inRect.right() - radius, inRect.top());
				inPath.quadTo(inRect.right(), inRect.top(), inRect.right(), inRect.top() + radius);
				inPath.lineTo(inRect.right(), inRect.bottom() - radius);
				inPath.quadTo(inRect.right(), inRect.bottom(), inRect.right() - radius, inRect.bottom());
				inPath.lineTo(inRect.left() + tailRadius, inRect.bottom());
				inPath.quadTo(inRect.left(), inRect.bottom(), inRect.left(), inRect.bottom() - tailRadius);
				inPath.lineTo(inRect.left(), inRect.top() + radius);
				inPath.quadTo(inRect.left(), inRect.top(), inRect.left() + radius, inRect.top());
			}

			p.fillPath(inPath, inBg);
			p.setPen(inFg);
			p.setFont(st::normalFont->f);
			p.drawText(inRect.adjusted(12, 0, -12, 0), Qt::AlignLeft | Qt::AlignVCenter, u"PixelGram Incoming"_q);
		}

		// Outgoing bubble (right)
		{
			const QRect outRect(width() - 234, 56, 210, 36);
			QPainterPath outPath;
			if (cfg.removeMessageTail) {
				outPath.addRoundedRect(outRect, radius, radius);
			} else {
				outPath.moveTo(outRect.left() + radius, outRect.top());
				outPath.lineTo(outRect.right() - radius, outRect.top());
				outPath.quadTo(outRect.right(), outRect.top(), outRect.right(), outRect.top() + radius);
				outPath.lineTo(outRect.right(), outRect.bottom() - tailRadius);
				outPath.quadTo(outRect.right(), outRect.bottom(), outRect.right() - tailRadius, outRect.bottom());
				outPath.lineTo(outRect.left() + radius, outRect.bottom());
				outPath.quadTo(outRect.left(), outRect.bottom(), outRect.left(), outRect.bottom() - radius);
				outPath.lineTo(outRect.left(), outRect.top() + radius);
				outPath.quadTo(outRect.left(), outRect.top(), outRect.left() + radius, outRect.top());
			}

			p.fillPath(outPath, outBg);
			p.setPen(outFg);
			p.setFont(st::normalFont->f);
			p.drawText(outRect.adjusted(12, 0, -12, 0), Qt::AlignLeft | Qt::AlignVCenter, u"PixelGram Outgoing"_q);
		}
	}
};

// ============================================================================
// 1. Root Section: PixelGram
// ============================================================================
class PixelGramSection final : public Section<PixelGramSection> {
public:
	PixelGramSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(u"PixelGram Desktop"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		const auto isMaterial = !CurrentConfig().classicTelegramSettings;
		if (isMaterial) {
			content->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(content);
				p.fillRect(content->rect(), PgPageBg());
			}, content->lifetime());
		}

		const auto margin = style::margins(
			style::ConvertScale(12),
			style::ConvertScale(6),
			style::ConvertScale(12),
			style::ConvertScale(6));

		content->add(object_ptr<PixelGramHeaderWidget>(content), margin);

		// Live search across all PixelGram sections, subsections, toggles & parameters
		const auto searchBoxWrap = content->add(
			object_ptr<Ui::RpWidget>(content),
			style::margins(
				style::ConvertScale(12),
				style::ConvertScale(4),
				style::ConvertScale(12),
				style::ConvertScale(6)));
		const auto searchField = Ui::CreateChild<Ui::InputField>(
			searchBoxWrap,
			st::dialogsFilter,
			rpl::single(Tr(u"Поиск по настройкам PixelGram…"_q, u"Search PixelGram settings…"_q)));
		searchField->show();
		const auto searchH = std::max(st::dialogsFilter.heightMin, style::ConvertScale(38));
		searchBoxWrap->resize(searchBoxWrap->width(), searchH);
		searchBoxWrap->sizeValue() | rpl::on_next([=](QSize sz) {
			const auto w = std::max(sz.width(), 40);
			searchField->resizeToWidth(w);
			searchField->moveToLeft(0, std::max((sz.height() - searchField->height()) / 2, 0), w);
		}, searchBoxWrap->lifetime());

		const auto searchResultsWrap = content->add(
			object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
				content,
				object_ptr<Ui::VerticalLayout>(content)),
			style::margins(
				style::ConvertScale(12),
				style::ConvertScale(2),
				style::ConvertScale(12),
				style::ConvertScale(6)));
		searchResultsWrap->toggle(false, anim::type::instant);

		const auto categoriesWrap = content->add(
			object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
				content,
				object_ptr<Ui::VerticalLayout>(content)));
		categoriesWrap->toggle(true, anim::type::instant);
		const auto categoriesInner = categoriesWrap->entity();

		const auto &cfg = CurrentConfig();

		// Core Categories (matching Android PixelGramSettingsActivity)
		const auto coreGroup = categoriesInner->add(
			object_ptr<PgCardGroup>(categoriesInner, Tr(u"Основные категории"_q, u"Core categories"_q)),
			margin);

		coreGroup->addRow(
			st::menuIconPalette,
			Tr(u"Кастом (Темы и вид)"_q, u"Appearance & Themes"_q),
			Tr(u"Палитра Material You, баннер профиля, вид настроек"_q, u"Material You palette, profile banner, UI design"_q),
			M3VariantTitle(cfg.m3ColorSchemeVariant, IsRussian()),
			[=] { controller()->showSettings(PixelGramAppearanceId()); },
			12);

		const auto ghostCount = cfg.activeGhostCount();
		coreGroup->addRow(
			st::menuIconStealth,
			Tr(u"Призрак (Ghost Mode)"_q, u"Ghost Mode"_q),
			Tr(u"Скрытие чтения, историй, онлайна и набора текста"_q, u"Hide read receipts, stories, online & typing"_q),
			ghostCount > 0
				? Tr(u"Вкл (%1/5)"_q, u"On (%1/5)"_q).arg(ghostCount)
				: Tr(u"Выкл"_q, u"Off"_q),
			[=] { controller()->showSettings(PixelGramGhostId()); },
			4);

		const auto spyCount = GetSpyArchiveCount();
		coreGroup->addRow(
			st::menuIconLock,
			Tr(u"Шпион (Spy Mode)"_q, u"Spy Mode"_q),
			Tr(u"Анти-удаление, архив удалённых и приватность"_q, u"Anti-delete, deleted archive & privacy"_q),
			Tr(u"%1 в архиве"_q, u"%1 archived"_q).arg(spyCount),
			[=] { controller()->showSettings(PixelGramSpyId()); },
			12);

		coreGroup->addRow(
			st::menuIconChatBubble,
			Tr(u"Чаты и сообщения"_q, u"Chats & Messages"_q),
			Tr(u"Пузыри, контекстное меню, стикеры и анимации"_q, u"Bubbles, context menu, stickers & animations"_q),
			QString(),
			[=] { controller()->showSettings(PixelGramChatsId()); },
			12);

		{
			int activeRules = 0;
			for (const auto &r : cfg.autoReplyRules) {
				if (r.enabled && !r.replyText.trimmed().isEmpty()) {
					++activeRules;
				}
			}
			coreGroup->addRow(
				st::menuIconForward,
				Tr(u"Автоответчик"_q, u"Auto-Reply"_q),
				Tr(u"По времени, пользователям и ключевым словам"_q, u"By schedule, users & message content"_q),
				cfg.autoReplyEnabled
					? Tr(u"Вкл (%1)"_q, u"On (%1)"_q).arg(activeRules)
					: Tr(u"Выкл"_q, u"Off"_q),
				[=] { controller()->showSettings(PixelGramAutoReplyId()); },
				4);
		}

		coreGroup->finish();

		// Tools & Security
		const auto toolsGroup = categoriesInner->add(
			object_ptr<PgCardGroup>(categoriesInner, Tr(u"Инструменты и защита"_q, u"Tools & Security"_q)),
			margin);

		toolsGroup->addRow(
			st::menuIconPowerUsage,
			Tr(u"Быстрая настройка"_q, u"Quick setup"_q),
			Tr(u"Тема, цвет и режим для слабых ПК"_q, u"Theme, color and performance"_q),
			QString(),
			[=] { Intro::ShowPixelGramSetup(&controller()->window()); },
			4);

		PixelGram::Plugins().ensureInitialized();
		toolsGroup->addRow(
			st::menuIconCustomize,
			Tr(u"Плагины (Python)"_q, u"Plugins (Python)"_q),
			Tr(u"Движок плагинов .plugin, каталог Telegram-каналов и хуки"_q, u"Desktop .plugin engine, Telegram channels catalog & hooks"_q),
			PixelGram::Plugins().isRunning()
				? Tr(u"Работает (%1)"_q, u"Running (%1)"_q).arg(PixelGram::Plugins().plugins().size())
				: Tr(u"Выкл"_q, u"Off"_q),
			[=] { ShowPixelGramPluginsWindow(controller()); },
			12);

		toolsGroup->addRow(
			st::menuIconLock,
			PixelGram::I18n(u"chat_lock_title"_q),
			PixelGram::I18n(u"chat_lock_sub"_q),
			PixelGram::ChatLockHasPin()
				? Tr(u"Вкл (%1)"_q, u"On (%1)"_q).arg(PixelGram::ChatLockLockedCount())
				: PixelGram::I18n(u"pg_off"_q),
			[=] { PixelGram::ShowChatLockSettingsBox(controller()); },
			4);

		toolsGroup->addRow(
			st::menuIconManage,
			Tr(u"Link Guard (Защита ссылок)"_q, u"Link Guard"_q),
			Tr(u"Проверка ссылок, антитрекер и база фишинга"_q, u"Link safety checks, tracker cleaner & phishing DB"_q),
			cfg.linkGuardCheckEnabled ? u"ON"_q : u"OFF"_q,
			[=] { controller()->showSettings(PixelGramLinkGuardId()); },
			4);

		toolsGroup->addRow(
			st::menuIconStorage,
			Tr(u"Прокси и прочее"_q, u"Proxy & Other"_q),
			Tr(u"WS-Proxy, локальный Premium, подтверждения, Webview"_q, u"WS-Proxy, local Premium, confirmations, Webview"_q),
			cfg.wsProxyEnabled ? Tr(u"Прокси Вкл"_q, u"Proxy On"_q) : Tr(u"Прокси Выкл"_q, u"Proxy Off"_q),
			[=] { controller()->showSettings(PixelGramOtherId()); },
			12);

		toolsGroup->addRow(
			st::menuIconTune,
			Tr(u"Конфиги и сброс"_q, u"Configs & Reset"_q),
			Tr(u"Экспорт и импорт настроек PixelGram в JSON"_q, u"Export and import PixelGram settings as JSON"_q),
			u"JSON"_q,
			[=] { ShowConfigsBox(controller()); },
			12);

		const auto availUpdate = PixelGram::AvailableUpdate();
		toolsGroup->addRow(
			st::menuIconRestore,
			Tr(u"Обновления PixelGram"_q, u"PixelGram Updates"_q),
			availUpdate
				? Tr(u"Доступна новая версия %1 — нажмите для установки"_q, u"New version %1 available — click to install"_q).arg(availUpdate->version)
				: Tr(u"Текущая версия %1 • Проверка с GitHub Releases"_q, u"Current version %1 • GitHub Releases"_q).arg(PixelGram::CurrentDesktopVersion()),
			availUpdate
				? u"v%1"_q.arg(availUpdate->version)
				: u"v%1"_q.arg(PixelGram::CurrentDesktopVersion()),
			[=] { PixelGram::CheckForUpdatesInteractive(controller(), true); },
			12);

		toolsGroup->addRow(
			st::menuIconInfo,
			Tr(u"Поддержать PixelGram"_q, u"Support PixelGram"_q),
			Tr(u"Добровольная поддержка проекта • значок и баннеры саппортера"_q, u"Optional project support • supporter badge & exclusive banners"_q),
			u"✦"_q,
			[=] { PixelGram::ShowSupportProjectBox(controller()); },
			4);

		toolsGroup->finish();

		const auto rebuildPgSearch = [=] {
			const auto rawQuery = searchField->getLastText().trimmed().toLower();
			const auto resList = searchResultsWrap->entity();
			while (resList->count() > 0) {
				delete resList->widgetAt(0);
			}
			if (rawQuery.isEmpty()) {
				searchResultsWrap->toggle(false, anim::type::instant);
				categoriesWrap->toggle(true, anim::type::instant);
				return;
			}
			categoriesWrap->toggle(false, anim::type::instant);
			searchResultsWrap->toggle(true, anim::type::instant);

			const auto words = rawQuery.split(QLatin1Char(' '), Qt::SkipEmptyParts);
			const auto entries = PixelGramSearchEntries();
			const auto group = resList->add(
				object_ptr<PgCardGroup>(resList, Tr(u"Результаты поиска"_q, u"Search results"_q)));
			int shown = 0;
			for (const auto &entry : entries) {
				QString haystack = entry.title.toLower();
				for (const auto &kw : entry.keywords) {
					haystack += QLatin1Char(' ') + kw.toLower();
				}
				haystack += QLatin1Char(' ') + PixelGramSectionSubtitle(entry.section).toLower();
				bool ok = true;
				for (const auto &w : words) {
					if (!haystack.contains(w)) {
						ok = false;
						break;
					}
				}
				if (!ok) {
					continue;
				}
				const auto iconPtr = entry.icon.icon ? entry.icon.icon : &st::menuIconTune;
				const auto sub = PixelGramSectionSubtitle(entry.section);
				const auto entryId = entry.id;
				const auto targetSec = entry.section;
				group->addRow(
					*iconPtr,
					entry.title,
					sub,
					QString(),
					[=] {
						if (entryId.startsWith(u"pg/action/"_q)
							&& PixelGramHandleSearchAction(controller(), entryId)) {
							return;
						}
						controller()->showSettings(targetSec);
					},
					12);
				++shown;
			}
			if (shown == 0) {
				delete resList->widgetAt(0);
				resList->add(
					object_ptr<Ui::FlatLabel>(
						resList,
						Tr(u"Ничего не найдено"_q, u"Nothing found"_q),
						st::boxDividerLabel),
					style::margins(style::ConvertScale(14), style::ConvertScale(10), style::ConvertScale(14), style::ConvertScale(10)));
			} else {
				group->finish();
			}
			resList->resizeToWidth(resList->width());
		};
		searchField->changes() | rpl::on_next(rebuildPgSearch, content->lifetime());

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// ============================================================================
// 2. Subpage: Ghost Mode
// ============================================================================
class PixelGramGhostSection final : public Section<PixelGramGhostSection> {
public:
	PixelGramGhostSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Невидимка"_q, u"Ghost Mode"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Быстрое управление"_q, u"Quick control"_q)));
		const auto syncing = std::make_shared<bool>(false);
		const auto masterSetter = std::make_shared<Fn<void(bool)>>();
		const auto childSetters = std::make_shared<std::vector<Fn<void(bool)>>>();
		AddToggle(content, rpl::single(Tr(u"Включить режим призрака (всё сразу)"_q, u"Enable Ghost Mode (all options)"_q)), cfg.activeGhostCount() > 0, [=](bool val) {
			if (*syncing) return;
			*syncing = true;
			CurrentConfig().setMasterGhostMode(val);
			SaveConfig();
			for (const auto &setter : *childSetters) {
				if (setter) setter(val);
			}
			*syncing = false;
		}, masterSetter.get());

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Режим инкогнито"_q, u"Incognito options"_q)));

		const auto syncMaster = [=] {
			if (*syncing) return;
			const auto any = CurrentConfig().activeGhostCount() > 0;
			CurrentConfig().ghostMode = any;
			SaveConfig();
			*syncing = true;
			if (*masterSetter) (*masterSetter)(any);
			*syncing = false;
		};

		auto addGhostToggle = [&](const QString &label, bool initial, Fn<void(bool)> onChange) {
			Fn<void(bool)> setter;
			AddToggle(content, rpl::single(label), initial, [=](bool val) {
				onChange(val);
				syncMaster();
			}, &setter);
			childSetters->push_back(std::move(setter));
		};

		addGhostToggle(Tr(u"Не передавать статус «В сети»"_q, u"Don't send online status"_q), cfg.dontSendOnline, [](bool val) {
			CurrentConfig().dontSendOnline = val;
		});

		addGhostToggle(Tr(u"Скрывать статус набора текста"_q, u"Hide typing indicator"_q), cfg.dontSendTyping, [](bool val) {
			CurrentConfig().dontSendTyping = val;
			CurrentConfig().hideTyping = val;
		});

		addGhostToggle(Tr(u"Не отмечать сообщения прочитанными"_q, u"Don't mark messages as read"_q), cfg.dontReadMessages, [](bool val) {
			CurrentConfig().dontReadMessages = val;
		});

		addGhostToggle(Tr(u"Не отмечать истории просмотренными"_q, u"Don't mark stories as viewed"_q), cfg.dontReadStories, [](bool val) {
			CurrentConfig().dontReadStories = val;
		});

		AddToggle(content, rpl::single(Tr(u"Отмечать прочитанным при отправке сообщения"_q, u"Mark read after sending message"_q)), cfg.markReadAfterAction, [](bool val) {
			CurrentConfig().markReadAfterAction = val;
			SaveConfig();
		});

		addGhostToggle(Tr(u"Автоматически переходить в офлайн"_q, u"Go offline automatically"_q), cfg.goOfflineAutomatically, [](bool val) {
			CurrentConfig().goOfflineAutomatically = val;
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Истории"_q, u"Stories"_q)));
		AddToggle(content, rpl::single(Tr(u"Предупреждать перед открытием историй"_q, u"Warn before opening stories"_q)), cfg.storyGhostAlert, [](bool val) {
			CurrentConfig().storyGhostAlert = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// ============================================================================
// 2b. Subpage: Spy Mode (matching Android PixelGramSpyActivity)
// ============================================================================
class PixelGramSpySection final : public Section<PixelGramSpySection> {
public:
	PixelGramSpySection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Шпион"_q, u"Spy Mode"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Сообщения и приватность"_q, u"Messages & Privacy"_q)));

		AddToggle(content, rpl::single(Tr(u"Анти-удаление сообщений"_q, u"Anti-delete messages"_q)), cfg.antiDelete, [](bool val) {
			CurrentConfig().antiDelete = val;
			SaveConfig();
		});

		const auto markText = [](const Config &c) {
			switch (c.antiDeleteMark) {
			case AntiDeleteMark::Text: return Tr(u"Текст «Удалено»"_q, u"Text \"deleted\""_q);
			case AntiDeleteMark::Emoji: return Tr(u"Эмодзи «🗑️»"_q, u"Trash icon"_q);
			case AntiDeleteMark::Hidden: return Tr(u"Скрыть метку"_q, u"Hidden"_q);
			case AntiDeleteMark::Custom: return Tr(u"Своя: "_q, u"Custom: "_q) + c.antiDeleteCustomMark;
			}
			return Tr(u"Текст «Удалено»"_q, u"Text \"deleted\""_q);
		};
		const auto markVal = std::make_shared<rpl::variable<QString>>(markText(cfg));
		const auto markBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Метка удалённых сообщений"_q, u"Deleted message mark"_q)),
			markVal->value(),
			st::settingsButtonNoIcon);
		markBtn->setClickedCallback([=] {
			const auto cur = static_cast<int>(CurrentConfig().antiDeleteMark);
			ShowChoiceBox(
				controller(),
				Tr(u"Метка удалённых сообщений"_q, u"Deleted message mark"_q),
				{
					Tr(u"Текст «Удалено»"_q, u"Text \"deleted\""_q),
					Tr(u"Эмодзи «🗑️»"_q, u"Trash icon"_q),
					Tr(u"Скрыть метку"_q, u"Hidden"_q),
					Tr(u"Свой текст или эмодзи…"_q, u"Custom text or emoji…"_q),
				},
				cur,
				[=](int idx) {
					if (idx == 3) {
						controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
							box->setTitle(rpl::single(Tr(u"Своя метка (текст или эмодзи)"_q, u"Custom mark (text or emoji)"_q)));
							const auto input = box->addRow(object_ptr<Ui::InputField>(
								box,
								st::defaultInputField,
								rpl::single(Tr(u"Например: удалено"_q, u"e.g. deleted"_q)),
								CurrentConfig().antiDeleteCustomMark));
							box->addButton(rpl::single(Tr(u"Сохранить"_q, u"Save"_q)), [=] {
								const auto t = input->getLastText().trimmed();
								CurrentConfig().antiDeleteCustomMark = t.isEmpty() ? Tr(u"удалено"_q, u"deleted"_q) : t;
								CurrentConfig().antiDeleteMark = AntiDeleteMark::Custom;
								SaveConfig();
								*markVal = markText(CurrentConfig());
								controller()->session().data().requestAllViewsResize();
								for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
								box->closeBox();
							});
							box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
						}));
					} else {
						CurrentConfig().antiDeleteMark = static_cast<AntiDeleteMark>(idx);
						SaveConfig();
						*markVal = markText(CurrentConfig());
						controller()->session().data().requestAllViewsResize();
						for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
					}
				});
		});

		static constexpr struct MarkColorOption {
			const char16_t *ru;
			const char16_t *en;
			uint32 value;
		} kMarkColors[] = {
			{ u"По умолчанию", u"Default", 0 },
			{ u"Красный", u"Red", 0xFFFF5252 },
			{ u"Оранжевый", u"Orange", 0xFFFF9800 },
			{ u"Зелёный", u"Green", 0xFF4CAF50 },
			{ u"Синий", u"Blue", 0xFF448AFF },
			{ u"Фиолетовый", u"Purple", 0xFFAB47BC },
			{ u"Розовый", u"Pink", 0xFFEC407A },
		};
		const auto colorName = [](uint32 val) {
			for (const auto &opt : kMarkColors) {
				if (opt.value == val) return Tr(opt.ru, opt.en);
			}
			return Tr(u"По умолчанию"_q, u"Default"_q);
		};
		const auto colorVal = std::make_shared<rpl::variable<QString>>(colorName(cfg.antiDeleteMarkColor));
		const auto colorBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Цвет метки удалённых"_q, u"Deleted mark color"_q)),
			colorVal->value(),
			st::settingsButtonNoIcon);
		colorBtn->setClickedCallback([=] {
			auto cur = 0;
			std::vector<QString> names;
			for (auto i = 0; i != int(std::size(kMarkColors)); ++i) {
				names.push_back(Tr(kMarkColors[i].ru, kMarkColors[i].en));
				if (kMarkColors[i].value == CurrentConfig().antiDeleteMarkColor) {
					cur = i;
				}
			}
			ShowChoiceBox(
				controller(),
				Tr(u"Цвет метки удалённых"_q, u"Deleted mark color"_q),
				std::move(names),
				cur,
				[=](int idx) {
					CurrentConfig().antiDeleteMarkColor = kMarkColors[idx].value;
					SaveConfig();
					*colorVal = Tr(kMarkColors[idx].ru, kMarkColors[idx].en);
					controller()->session().data().requestAllViewsResize();
					for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
				});
		});

		AddToggle(content, rpl::single(Tr(u"Полупрозрачность удалённых сообщений"_q, u"Translucent deleted messages"_q)), cfg.translucentDeletedMessages, [=](bool val) {
			CurrentConfig().translucentDeletedMessages = val;
			SaveConfig();
			controller()->session().data().requestAllViewsResize();
			for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
		});

		AddToggle(content, rpl::single(Tr(u"Сохранять историю изменений (редакции)"_q, u"Save message edit history"_q)), cfg.saveMessageRevisions, [](bool val) {
			CurrentConfig().saveMessageRevisions = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Обход запрета копирования и пересылки"_q, u"Bypass copy & forward restrictions"_q)), cfg.bypassProtection, [](bool val) {
			CurrentConfig().bypassProtection = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отображать Peer ID в профиле"_q, u"Show Peer ID in profile"_q)), cfg.showPeerId, [](bool val) {
			CurrentConfig().showPeerId = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Архив удалённых сообщений"_q, u"Deleted Messages Archive"_q)));

		const auto archiveCountVar = std::make_shared<rpl::variable<QString>>(
			Tr(u"%1 сообщ."_q, u"%1 msgs"_q).arg(GetSpyArchiveCount()));
		const auto openArchiveBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Открыть архив удалённых"_q, u"Open deleted archive"_q)),
			archiveCountVar->value(),
			st::settingsButton,
			{ &st::menuIconLock });
		openArchiveBtn->setClickedCallback([=] {
			ShowSpyArchiveBox(controller());
		});

		const auto cleanText = [](int days) {
			return (days <= 0) ? Tr(u"Выкл"_q, u"Off"_q) : Tr(u"%1 дн."_q, u"%1 d"_q).arg(days);
		};
		const auto cleanVal = std::make_shared<rpl::variable<QString>>(cleanText(cfg.spyAutoCleanDays));
		const auto cleanBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Автоочистка архива"_q, u"Archive auto-clean"_q)),
			cleanVal->value(),
			st::settingsButtonNoIcon);
		cleanBtn->setClickedCallback([=] {
			const int presets[] = { 0, 7, 30, 90 };
			auto cur = 0;
			for (auto i = 0; i != 4; ++i) {
				if (presets[i] == CurrentConfig().spyAutoCleanDays) {
					cur = i;
					break;
				}
			}
			ShowChoiceBox(
				controller(),
				Tr(u"Автоочистка архива"_q, u"Archive auto-clean"_q),
				{
					Tr(u"Выкл (хранить всё)"_q, u"Off (keep all)"_q),
					Tr(u"Старше 7 дней"_q, u"Older than 7 days"_q),
					Tr(u"Старше 30 дней"_q, u"Older than 30 days"_q),
					Tr(u"Старше 90 дней"_q, u"Older than 90 days"_q),
				},
				cur,
				[=](int idx) {
					const auto next = presets[idx];
					CurrentConfig().spyAutoCleanDays = next;
					SaveConfig();
					PruneSpyArchive();
					*cleanVal = cleanText(next);
					*archiveCountVar = Tr(u"%1 сообщ."_q, u"%1 msgs"_q).arg(GetSpyArchiveCount());
				});
		});

		const auto exportBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Экспортировать архив в JSON (буфер)"_q, u"Export archive to JSON (clipboard)"_q)),
			st::settingsButton,
			{ &st::menuIconCopy });
		exportBtn->setClickedCallback([=] {
			const auto json = ExportSpyArchiveJson();
			if (auto cb = QGuiApplication::clipboard()) {
				cb->setText(json);
			}
			controller()->showToast(Tr(u"Архив Шпиона скопирован в буфер обмена"_q, u"Spy archive copied to clipboard"_q));
		});

		const auto importBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Импортировать архив из JSON (буфер)"_q, u"Import archive from JSON (clipboard)"_q)),
			st::settingsButton,
			{ &st::menuIconRestore });
		importBtn->setClickedCallback([=] {
			const auto cb = QGuiApplication::clipboard();
			const auto added = ImportSpyArchiveJson(cb ? cb->text() : QString());
			if (added >= 0) {
				*archiveCountVar = Tr(u"%1 сообщ."_q, u"%1 msgs"_q).arg(GetSpyArchiveCount());
				controller()->showToast(Tr(u"Импортировано записей: %1"_q, u"Imported entries: %1"_q).arg(added));
			} else {
				controller()->showToast(Tr(u"В буфере нет корректного JSON архива"_q, u"No valid archive JSON in clipboard"_q));
			}
		});

		const auto clearBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Очистить архив удалённых"_q, u"Clear deleted archive"_q)),
			st::settingsAttentionButtonWithIcon,
			{ &st::menuIconDelete });
		clearBtn->setClickedCallback([=] {
			controller()->show(Ui::MakeConfirmBox({
				.text = rpl::single(Tr(
					u"Удалить все сохранённые записи из архива удалённых сообщений?"_q,
					u"Delete all saved entries from the deleted messages archive?"_q)),
				.confirmed = [=](Fn<void()> close) {
					ClearSpyArchive();
					*archiveCountVar = Tr(u"0 сообщ."_q, u"0 msgs"_q);
					controller()->showToast(Tr(u"Архив Шпиона очищен"_q, u"Spy archive cleared"_q));
					close();
				},
				.confirmText = rpl::single(Tr(u"Очистить"_q, u"Clear"_q)),
			}));
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// ============================================================================
// 3. Subpage: Appearance
// ============================================================================
class PixelGramAppearanceSection final : public Section<PixelGramAppearanceSection> {
public:
	PixelGramAppearanceSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Внешний вид"_q, u"Appearance"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();
		const auto margin = style::margins(
			style::ConvertScale(12),
			style::ConvertScale(6),
			style::ConvertScale(12),
			style::ConvertScale(6));

		// Top live chat preview card (matches Android "Кастом")
		const auto preview = content->add(object_ptr<PgChatPreviewCard>(content), margin);

		Ui::AddSkip(content, 6);
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Профиль PixelGram"_q, u"PixelGram Profile"_q)));

		const auto bannerSummary = [](const Config &c) -> QString {
			if (c.profileBannerType == u"solid"_q) return Tr(u"Однотонный"_q, u"Solid color"_q);
			if (c.profileBannerType == u"pattern"_q) return Tr(u"Узор"_q, u"Pattern"_q);
			if (c.profileBannerType == u"image"_q) return Tr(u"Картинка"_q, u"Image"_q);
			if (c.profileBannerType == u"gif"_q) return u"GIF"_q;
			if (c.profileBannerType == u"mp4"_q) return u"MP4"_q;
			return Tr(u"Не задан"_q, u"None"_q);
		};
		const auto bannerVal = std::make_shared<rpl::variable<QString>>(bannerSummary(cfg));
		const auto bannerBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Баннер профиля"_q, u"Profile banner"_q)),
			bannerVal->value(),
			st::settingsButtonNoIcon);
		bannerBtn->setClickedCallback([=] {
			const auto selfId = controller()->session().userId().bare;
			PixelGram::ShowProfileBannerBox(controller(), selfId, [=] {
				*bannerVal = bannerSummary(CurrentConfig());
				for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
			});
		});

		AddToggle(
			content,
			rpl::single(Tr(u"Значок PixelGram рядом с ником"_q, u"Show PixelGram badge next to name"_q)),
			cfg.pixelgramBadgeEnabled,
			[=](bool val) {
				CurrentConfig().pixelgramBadgeEnabled = val;
				SaveConfig();
				PixelGram::SyncSelfProfileToCloud(controller()->session().userId().bare);
				for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
			});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Темы и внешний вид"_q, u"Themes & Appearance"_q)));

		// Unified Interface Design selector + expandable per-component toggles
		const auto designSummary = [](const Config &c) -> QString {
			const auto s = !c.classicTelegramSettings;
			const auto cl = c.materialChatList;
			const auto ch = c.materialChats;
			const auto pr = c.materialProfile;
			const auto sb = c.materialSidebar;
			const auto qr = c.materialQrCode;
			const auto pal = c.materialPalette;
			if (s && cl && ch && pr && sb && qr && pal) {
				return u"Material Design"_q;
			}
			if (!s && !cl && !ch && !pr && !sb && !qr && !pal) {
				return Tr(u"Обычный (Telegram)"_q, u"Classic (Telegram)"_q);
			}
			return Tr(u"Свой"_q, u"Custom"_q);
		};
		const auto designVal = std::make_shared<rpl::variable<QString>>(
			designSummary(cfg));
		const auto reloadSettingsView = [=] {
			const auto weak = base::make_weak(controller());
			crl::on_main(weak, [weak] {
				if (const auto strong = weak.get()) {
					strong->showSettings(
						PixelGramAppearanceId(),
						Window::SectionShow(Window::SectionShow::Way::ClearStack));
				}
			});
		};
		const auto applyDesignNow = [=](bool reloadSettings) {
			SaveConfig();
			*designVal = designSummary(CurrentConfig());
			controller()->session().data().requestAllViewsResize();
			ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
			preview->update();
			if (const auto w = window()) {
				w->update();
			}
			if (reloadSettings) {
				reloadSettingsView();
			}
		};

		auto setSettingsToggle = std::make_shared<Fn<void(bool)>>();
		auto setChatListToggle = std::make_shared<Fn<void(bool)>>();
		auto setChatsToggle = std::make_shared<Fn<void(bool)>>();
		auto setProfileToggle = std::make_shared<Fn<void(bool)>>();
		auto setSidebarToggle = std::make_shared<Fn<void(bool)>>();
		auto setQrToggle = std::make_shared<Fn<void(bool)>>();
		auto setPaletteToggle = std::make_shared<Fn<void(bool)>>();

		const auto designBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Дизайн интерфейса"_q, u"Interface design"_q)),
			designVal->value(),
			st::settingsButtonNoIcon);
		designBtn->setClickedCallback([=] {
			const auto &c = CurrentConfig();
			const auto isAllClassic = c.classicTelegramSettings
				&& !c.materialChatList
				&& !c.materialChats
				&& !c.materialProfile
				&& !c.materialSidebar
				&& !c.materialQrCode
				&& !c.materialPalette;
			const auto cur = isAllClassic ? 0 : 1;
			ShowChoiceBox(
				controller(),
				Tr(u"Дизайн интерфейса"_q, u"Interface design"_q),
				{
					Tr(u"Обычный дизайн (Telegram)"_q, u"Classic design (Telegram)"_q),
					u"Material Design (PixelGram)"_q,
				},
				cur,
				[=](int idx) {
					const auto material = (idx == 1);
					auto &mc = CurrentConfig();
					const auto settingsChanged = (mc.classicTelegramSettings == material);
					mc.classicTelegramSettings = !material;
					mc.materialChatList = material;
					mc.materialChats = material;
					mc.materialProfile = material;
					mc.materialSidebar = material;
					mc.materialQrCode = material;
					mc.materialPalette = material;
					if (*setSettingsToggle) (*setSettingsToggle)(material);
					if (*setChatListToggle) (*setChatListToggle)(material);
					if (*setChatsToggle) (*setChatsToggle)(material);
					if (*setProfileToggle) (*setProfileToggle)(material);
					if (*setSidebarToggle) (*setSidebarToggle)(material);
					if (*setQrToggle) (*setQrToggle)(material);
					if (*setPaletteToggle) (*setPaletteToggle)(material);
					applyDesignNow(settingsChanged);
				});
		});

		const auto expandLabel = std::make_shared<rpl::variable<QString>>(
			Tr(u"Развернуть ▾"_q, u"Expand ▾"_q));
		const auto expandBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Настроить компоненты отдельно"_q, u"Customize components individually"_q)),
			expandLabel->value(),
			st::settingsButtonNoIcon);
		const auto componentsWrap = content->add(
			object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
				content,
				object_ptr<Ui::VerticalLayout>(content),
				style::margins(style::ConvertScale(14), 0, 0, style::ConvertScale(4))));
		componentsWrap->toggle(false, anim::type::instant);
		expandBtn->setClickedCallback([=] {
			const auto next = !componentsWrap->toggled();
			componentsWrap->toggle(next, anim::type::normal);
			*expandLabel = next ? Tr(u"Свернуть ▴"_q, u"Collapse ▴"_q) : Tr(u"Развернуть ▾"_q, u"Expand ▾"_q);
		});

		const auto compList = componentsWrap->entity();
		AddToggle(
			compList,
			rpl::single(Tr(u"Настройки (карточки Material)"_q, u"Settings (Material cards)"_q)),
			!cfg.classicTelegramSettings,
			[=](bool v) {
				if (CurrentConfig().classicTelegramSettings == !v) {
					return;
				}
				CurrentConfig().classicTelegramSettings = !v;
				applyDesignNow(true);
			},
			setSettingsToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"Список чатов (карточки Material)"_q, u"Chat list (Material cards)"_q)),
			cfg.materialChatList,
			[=](bool v) {
				CurrentConfig().materialChatList = v;
				applyDesignNow(false);
			},
			setChatListToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"Чаты и поле ввода (Material)"_q, u"Chats & input bar (Material)"_q)),
			cfg.materialChats,
			[=](bool v) {
				CurrentConfig().materialChats = v;
				applyDesignNow(false);
			},
			setChatsToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"Профиль и боковые панели (Material)"_q, u"Profile & side panels (Material)"_q)),
			cfg.materialProfile,
			[=](bool v) {
				CurrentConfig().materialProfile = v;
				applyDesignNow(false);
			},
			setProfileToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"Папки и боковая панель (Material)"_q, u"Folders & sidebar (Material)"_q)),
			cfg.materialSidebar,
			[=](bool v) {
				CurrentConfig().materialSidebar = v;
				applyDesignNow(false);
			},
			setSidebarToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"QR-код (Material Expressive)"_q, u"QR code (Material Expressive)"_q)),
			cfg.materialQrCode,
			[=](bool v) {
				CurrentConfig().materialQrCode = v;
				applyDesignNow(false);
			},
			setQrToggle.get());
		AddToggle(
			compList,
			rpl::single(Tr(u"Палитра Material You"_q, u"Material You palette"_q)),
			cfg.materialPalette,
			[=](bool v) {
				CurrentConfig().materialPalette = v;
				applyDesignNow(false);
			},
			setPaletteToggle.get());

		// Themes
		const auto variantVal = std::make_shared<rpl::variable<QString>>(
			M3VariantTitle(cfg.m3ColorSchemeVariant, IsRussian()));
		const auto variantBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Темы"_q, u"Themes"_q)),
			variantVal->value(),
			st::settingsButtonNoIcon);
		variantBtn->setClickedCallback([=] {
			ShowThemeVariantBox(controller(), [=](int idx) {
				auto &c = CurrentConfig();
				c.m3ColorSchemeVariant = idx;
				SaveConfig();
				*variantVal = M3VariantTitle(idx, IsRussian());
				ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
				preview->update();
			});
		});

		// M3 Contrast
		const auto contrastVal = std::make_shared<rpl::variable<QString>>(
			QString::number(cfg.m3ContrastLevel, 'f', 1));
		const auto contrastBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Контрастность М3"_q, u"M3 Contrast"_q)),
			contrastVal->value(),
			st::settingsButtonNoIcon);
		contrastBtn->setClickedCallback([=] {
			ShowContrastBox(controller(), [=](double val) {
				CurrentConfig().m3ContrastLevel = val;
				SaveConfig();
				*contrastVal = QString::number(val, 'f', 1);
				ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
				preview->update();
			});
		});

		// Accent color
		const auto hexLabel = [](uint32 argb) {
			return QString::fromLatin1("#%1")
				.arg(argb & 0xFFFFFF, 6, 16, QLatin1Char('0'))
				.toUpper();
		};
		const auto seedVal = std::make_shared<rpl::variable<QString>>(hexLabel(cfg.m3SeedColor));
		const auto seedBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Акцент"_q, u"Accent"_q)),
			seedVal->value(),
			st::settingsButtonNoIcon);
		seedBtn->setClickedCallback([=] {
			ShowAccentColorBox(controller(), [=](uint32 argb) {
				CurrentConfig().m3SeedColor = argb;
				SaveConfig();
				*seedVal = hexLabel(argb);
				if (!CurrentConfig().materialPalette) {
					const auto color = QColor::fromRgba(argb);
					const auto active = Window::Theme::Background()->themeObject();
					const auto schemes = Window::Theme::EmbeddedThemes();
					const auto it = ranges::find(
						schemes,
						active.pathAbsolute,
						&Window::Theme::EmbeddedScheme::path);
					if (it != end(schemes)) {
						auto &settings = Core::App().settings();
						if (settings.systemAccentColorEnabled()) {
							settings.setSystemAccentColorEnabled(false);
						}
						settings.themesAccentColors().set(it->type, color);
						Local::writeSettings();
					}
				}
				ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
				preview->update();
			});
		});

		// Avatar shapes
		const auto shapeVal = std::make_shared<rpl::variable<QString>>(AvatarShapeName(cfg.avatarShape));
		const auto shapeBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Форма аватарок"_q, u"Avatar shape"_q)),
			shapeVal->value(),
			st::settingsButtonNoIcon);
		shapeBtn->setClickedCallback([=] {
			ShowAvatarShapeBox(controller(), [=] {
				*shapeVal = AvatarShapeName(CurrentConfig().avatarShape);
				preview->update();
			});
		});

		// Chat background
		const auto repaintAllWidgets = [] {
			for (const auto w : QApplication::allWidgets()) {
				w->update();
			}
		};
		const auto chatBgVal = std::make_shared<rpl::variable<QString>>(
			PixelGram::ChatBgModeTitle(cfg.chatBgMode));
		const auto chatBgBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Фон чата"_q, u"Chat background"_q)),
			chatBgVal->value(),
			st::settingsButtonNoIcon);
		chatBgBtn->setClickedCallback([=] {
			const auto cur = std::clamp(CurrentConfig().chatBgMode, 0, 8);
			ShowChoiceBox(
				controller(),
				Tr(u"Фон чата"_q, u"Chat background"_q),
				{
					PixelGram::ChatBgModeTitle(0),
					PixelGram::ChatBgModeTitle(1),
					PixelGram::ChatBgModeTitle(2),
					PixelGram::ChatBgModeTitle(3),
					PixelGram::ChatBgModeTitle(4),
					PixelGram::ChatBgModeTitle(5),
					PixelGram::ChatBgModeTitle(6),
					PixelGram::ChatBgModeTitle(7),
					PixelGram::ChatBgModeTitle(8),
				},
				cur,
				[=](int idx) {
					if (idx == 8) {
						const auto picked = QFileDialog::getOpenFileName(
							window(),
							Tr(u"Выберите картинку для фона чата"_q, u"Choose chat background image"_q),
							QString(),
							Tr(u"Изображения (*.png *.jpg *.jpeg *.webp *.bmp)"_q, u"Images (*.png *.jpg *.jpeg *.webp *.bmp)"_q));
						if (picked.isEmpty()) {
							return;
						}
						const auto fi = QFileInfo(picked);
						auto ext = fi.suffix().toLower();
						if (ext.isEmpty()) {
							ext = u"png"_q;
						}
						const auto dir = cWorkingDir() + u"tdata"_q;
						QDir().mkpath(dir);
						const auto dst = dir + u"/pixelgram_chat_bg."_q + ext;
						QFile::remove(dst);
						if (QFile::copy(picked, dst)) {
							CurrentConfig().chatBgImagePath = dst;
						} else {
							CurrentConfig().chatBgImagePath = picked;
						}
						CurrentConfig().chatBgMode = 8;
					} else {
						CurrentConfig().chatBgMode = std::clamp(idx, 0, 7);
					}
					SaveConfig();
					*chatBgVal = PixelGram::ChatBgModeTitle(CurrentConfig().chatBgMode);
					preview->update();
					repaintAllWidgets();
				});
		});

		AddToggle(content, rpl::single(Tr(u"Частицы на фоне чата (Снег / Сакура / …)"_q, u"Particles in chat background"_q)), cfg.snowInChat, [=](bool val) {
			CurrentConfig().snowInChat = val;
			SaveConfig();
			preview->update();
			repaintAllWidgets();
		});

		AddToggle(content, rpl::single(Tr(u"Частицы в списке чатов"_q, u"Particles in chat list"_q)), cfg.snowInDialogs, [=](bool val) {
			CurrentConfig().snowInDialogs = val;
			SaveConfig();
			repaintAllWidgets();
		});

		const auto particleStyleName = [](int idx) {
			switch (idx) {
			case 1: return Tr(u"Сакура"_q, u"Sakura petals"_q);
			case 2: return Tr(u"Матрица"_q, u"Matrix rain"_q);
			case 3: return Tr(u"Дождь"_q, u"Rain"_q);
			case 4: return Tr(u"Осенние листья"_q, u"Autumn leaves"_q);
			default: return Tr(u"Снежинки"_q, u"Snowflakes"_q);
			}
		};
		const auto particleVal = std::make_shared<rpl::variable<QString>>(
			particleStyleName(cfg.snowParticleStyle));
		const auto particleBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Стиль частиц"_q, u"Particle effect style"_q)),
			particleVal->value(),
			st::settingsButtonNoIcon);
		particleBtn->setClickedCallback([=] {
			ShowChoiceBox(
				controller(),
				Tr(u"Стиль частиц"_q, u"Particle effect style"_q),
				{
					particleStyleName(0),
					particleStyleName(1),
					particleStyleName(2),
					particleStyleName(3),
					particleStyleName(4),
				},
				std::clamp(CurrentConfig().snowParticleStyle, 0, 4),
				[=](int idx) {
					CurrentConfig().snowParticleStyle = std::clamp(idx, 0, 4);
					if (!CurrentConfig().snowInChat && !CurrentConfig().snowInDialogs) {
						CurrentConfig().snowInChat = true;
					}
					SaveConfig();
					*particleVal = particleStyleName(CurrentConfig().snowParticleStyle);
					preview->update();
					repaintAllWidgets();
				});
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Интерфейс"_q, u"Interface"_q)));

		const auto headerTitleLabel = [](const Config &c) -> QString {
			switch (c.dialogsHeaderTitleMode) {
			case 0: return u"Telegram"_q;
			case 2: return Tr(u"Имя аккаунта"_q, u"Account name"_q);
			case 3: return u"@username"_q;
			case 4: return c.dialogsHeaderCustomTitle.trimmed().isEmpty()
				? Tr(u"Свой текст"_q, u"Custom text"_q)
				: c.dialogsHeaderCustomTitle.trimmed();
			default: return u"PixelGram"_q;
			}
		};
		const auto headerTitleVal = std::make_shared<rpl::variable<QString>>(headerTitleLabel(cfg));
		const auto headerTitleBtn = AddButtonWithLabel(
			content,
			rpl::single(PixelGram::I18n(u"header_title"_q)),
			headerTitleVal->value(),
			st::settingsButtonNoIcon);
		headerTitleBtn->setClickedCallback([=] {
			ShowChoiceBox(
				controller(),
				PixelGram::I18n(u"header_title"_q),
				{
					u"Telegram"_q,
					u"PixelGram"_q,
					Tr(u"Имя аккаунта"_q, u"Account name"_q),
					u"@username"_q,
					Tr(u"Свой текст…"_q, u"Custom text…"_q),
				},
				std::clamp(CurrentConfig().dialogsHeaderTitleMode, 0, 4),
				[=](int idx) {
					if (idx == 4) {
						controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
							box->setTitle(rpl::single(PixelGram::I18n(u"header_title"_q)));
							const auto input = box->addRow(object_ptr<Ui::InputField>(
								box,
								st::defaultInputField,
								rpl::single(Tr(u"Например: PixelGram"_q, u"e.g. PixelGram"_q)),
								CurrentConfig().dialogsHeaderCustomTitle));
							box->addButton(rpl::single(PixelGram::I18n(u"save"_q)), [=] {
								CurrentConfig().dialogsHeaderCustomTitle = input->getLastText().trimmed();
								CurrentConfig().dialogsHeaderTitleMode = 4;
								SaveConfig();
								*headerTitleVal = headerTitleLabel(CurrentConfig());
								controller()->widget()->updateTitle();
								box->closeBox();
							});
							box->addButton(rpl::single(PixelGram::I18n(u"cancel"_q)), [=] { box->closeBox(); });
						}));
					} else {
						CurrentConfig().dialogsHeaderTitleMode = std::clamp(idx, 0, 3);
						SaveConfig();
						*headerTitleVal = headerTitleLabel(CurrentConfig());
						controller()->widget()->updateTitle();
					}
				});
		});

		AddToggle(content, rpl::single(Tr(u"Пункт «Блокировать чат» в меню чата"_q, u"Show \"Lock chat\" in chat menu"_q)), cfg.chatMenuShowLock, [](bool val) {
			CurrentConfig().chatMenuShowLock = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Пункты удалённых сообщений в меню чата"_q, u"Show deleted-message items in chat menu"_q)), cfg.chatMenuShowDeleted, [](bool val) {
			CurrentConfig().chatMenuShowDeleted = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отключить кастомные фоны чатов"_q, u"Disable custom chat wallpapers"_q)), cfg.disableCustomBackgrounds, [](bool val) {
			CurrentConfig().disableCustomBackgrounds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Скрывать эмодзи-статусы пользователей"_q, u"Hide user emoji statuses"_q)), cfg.hidePremiumStatuses, [](bool val) {
			CurrentConfig().hidePremiumStatuses = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Моноширинный шрифт сообщений"_q, u"Monospace message font"_q)), !cfg.monospaceFont.isEmpty(), [](bool val) {
			CurrentConfig().monospaceFont = val ? u"Roboto Mono"_q : QString();
			style::SetCustomMonospaceFont(CurrentConfig().monospaceFont);
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Папки и системный трей"_q, u"Folders & System Tray"_q)));
		AddToggle(content, rpl::single(Tr(u"Скрыть вкладку «Все чаты»"_q, u"Hide \"All Chats\" tab"_q)), cfg.hideAllChatsTab, [=](bool val) {
			CurrentConfig().hideAllChatsTab = val;
			SaveConfig();
			controller()->session().data().chatsFilters().notifyChanged();
		});

		AddToggle(content, rpl::single(Tr(u"Монохромная иконка в трее"_q, u"Monochrome tray icon"_q)), cfg.trayGhostMode, [](bool val) {
			CurrentConfig().trayGhostMode = val;
			SaveConfig();
			Core::App().settings().setTrayIconMonochrome(val);
			Core::App().saveSettingsDelayed();
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// ============================================================================
// 4. Subpage: Chats
// ============================================================================
class PixelGramChatsSection final : public Section<PixelGramChatsSection> {
public:
	PixelGramChatsSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Чаты"_q, u"Chats"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Пузыри сообщений Material 3"_q, u"Material 3 Message Bubbles"_q)));

		const auto bubblePreview = content->add(object_ptr<LiveBubblePreview>(content));
		Ui::AddSkip(content, 6);

		content->add(object_ptr<Ui::FlatLabel>(
			content,
			rpl::single(Tr(u"Радиус скругления пузырей (px)"_q, u"Bubble corner radius (px)"_q)),
			st::boxDividerLabel),
			style::margins(16, 6, 16, 4));

		const auto bubbleRadiusSlider = content->add(
			object_ptr<Ui::SettingsSlider>(content, st::settingsSlider),
			style::margins(16, 4, 16, 8));
		bubbleRadiusSlider->addSection("8px");
		bubbleRadiusSlider->addSection("12px");
		bubbleRadiusSlider->addSection("16px");
		bubbleRadiusSlider->addSection("20px");
		bubbleRadiusSlider->addSection("24px");
		const auto radiusIndex = std::clamp((cfg.messageBubbleRadius - 8) / 4, 0, 4);
		bubbleRadiusSlider->setActiveSectionFast(radiusIndex);

		bubbleRadiusSlider->sectionActivated() | rpl::on_next([=](int section) {
			CurrentConfig().messageBubbleRadius = 8 + section * 4;
			SaveConfig();
			bubblePreview->update();
		}, content->lifetime());

		AddToggle(content, rpl::single(Tr(u"Отключить хвостик у сообщений"_q, u"Remove message bubble tails"_q)), cfg.removeMessageTail, [=](bool val) {
			CurrentConfig().removeMessageTail = val;
			SaveConfig();
			bubblePreview->update();
		});

		AddToggle(content, rpl::single(Tr(u"Полупрозрачность удалённых сообщений"_q, u"Translucent deleted messages"_q)), cfg.translucentDeletedMessages, [](bool val) {
			CurrentConfig().translucentDeletedMessages = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Скрыть стрелку пересылки рядом с сообщением"_q, u"Hide side share button next to messages"_q)), cfg.hideSideShareButton, [](bool val) {
			CurrentConfig().hideSideShareButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отключить цветные цитаты и ответы"_q, u"Disable colorful replies & quotes"_q)), cfg.disableColorfulReplies, [](bool val) {
			CurrentConfig().disableColorfulReplies = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Автораскрытие скрытых сообщений"_q, u"Auto-reveal spoilers"_q)), cfg.autoRevealSpoilers, [=](bool val) {
			CurrentConfig().autoRevealSpoilers = val;
			SaveConfig();
			controller()->session().data().requestAllViewsResize();
			for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
		});

		AddToggle(content, rpl::single(Tr(u"Бесконечные закрепы чатов"_q, u"Unlimited pinned chats"_q)), cfg.unlimitedPinnedChats, [=](bool val) {
			CurrentConfig().unlimitedPinnedChats = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Огоньки в ЛС (стрики)"_q, u"DM chat streaks"_q)), cfg.dmStreaksEnabled, [=](bool val) {
			CurrentConfig().dmStreaksEnabled = val;
			SaveConfig();
			for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Контекстное меню сообщений"_q, u"Message Context Menu"_q)));

		const auto addMenuCycle = [&](const QString &title, ContextMenuDisplay &valRef) {
			const auto textForVal = [](ContextMenuDisplay v) {
				return (v == ContextMenuDisplay::Shown)
					? Tr(u"Всегда"_q, u"Always"_q)
					: (v == ContextMenuDisplay::Extended)
					? u"Shift + Ctrl"_q
					: Tr(u"Скрыто"_q, u"Hidden"_q);
			};

			const auto labelValue = std::make_shared<rpl::variable<QString>>(textForVal(valRef));
			const auto btn = AddButtonWithLabel(
				content,
				rpl::single(title),
				labelValue->value(),
				st::settingsButtonNoIcon);

			btn->setClickedCallback([=, &valRef] {
				ShowChoiceBox(
					controller(),
					title,
					{
						Tr(u"Всегда"_q, u"Always"_q),
						u"Shift + Ctrl"_q,
						Tr(u"Скрыто"_q, u"Hidden"_q),
					},
					static_cast<int>(valRef),
					[=, &valRef](int idx) {
						valRef = static_cast<ContextMenuDisplay>(idx);
						SaveConfig();
						*labelValue = textForVal(valRef);
					});
			});
		};

		addMenuCycle(Tr(u"Снимок сообщения"_q, u"Message screenshot"_q), cfg.menuMessageShot);
		addMenuCycle(Tr(u"Список реакций"_q, u"Reactions list"_q), cfg.menuReactions);
		addMenuCycle(Tr(u"Просмотры сообщения"_q, u"Message views"_q), cfg.menuViews);
		addMenuCycle(Tr(u"Скрыть локально"_q, u"Hide locally"_q), cfg.menuHideLocally);
		addMenuCycle(Tr(u"Сообщения автора"_q, u"Author's messages"_q), cfg.menuUserMessages);

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Строка ввода сообщения"_q, u"Message Input Bar"_q)));

		AddToggle(content, rpl::single(Tr(u"Отображать кнопку подарка"_q, u"Show gift button"_q)), cfg.showGiftButton, [](bool val) {
			CurrentConfig().showGiftButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отображать кнопку записи голоса"_q, u"Show voice record button"_q)), cfg.showVoiceButton, [](bool val) {
			CurrentConfig().showVoiceButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Звуки интерфейса (UI Sound Effects)"_q, u"UI sound effects"_q)), cfg.uiSounds, [](bool val) {
			CurrentConfig().uiSounds = val;
			SaveConfig();
		});

		AddToggle(
			content,
			rpl::single(PixelGram::I18n(u"collapse_voice"_q)),
			cfg.collapseVoiceTranscripts,
			[=](bool val) {
				CurrentConfig().collapseVoiceTranscripts = val;
				SaveConfig();
				controller()->session().data().requestAllViewsResize();
			});

		AddToggle(
			content,
			rpl::single(Tr(
				u"Скрывать расшифровку ГС и кружков в списке чатов"_q,
				u"Hide voice & video note transcription in chat list"_q)),
			cfg.hideVoiceTranscriptionInDialogs,
			[=](bool val) {
				CurrentConfig().hideVoiceTranscriptionInDialogs = val;
				SaveConfig();
				for (const auto w : QApplication::allWidgets()) {
					w->update();
				}
			});

		AddToggle(content, rpl::single(Tr(u"Анимация морфинга кнопки записи (Material 3)"_q, u"Voice button morph animation (M3)"_q)), cfg.dynamicVoiceMorph, [](bool val) {
			CurrentConfig().dynamicVoiceMorph = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Анимация набора и стирания текста (Fluid Typing & Erase)"_q, u"Fluid typing & erase animation"_q)), cfg.typingAnimation, [](bool val) {
			CurrentConfig().typingAnimation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Анимированные касания (AnimTou - Fluid Touch Ripples)"_q, u"Fluid touch ripples (AnimTou)"_q)), cfg.animTouRipples, [](bool val) {
			CurrentConfig().animTouRipples = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Плавный инерционный скролл колёсиком"_q, u"Smooth inertial mouse-wheel scroll"_q)), cfg.smoothInertialScroll, [](bool val) {
			CurrentConfig().smoothInertialScroll = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Плавный переезд индикатора папок"_q, u"Sliding folder pill indicator"_q)), cfg.animSlidingPill, [](bool val) {
			CurrentConfig().animSlidingPill = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Пружинное появление сообщений"_q, u"Spring message pop-in"_q)), cfg.animSpringMessages, [](bool val) {
			CurrentConfig().animSpringMessages = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Живые реакции и отклик карточек"_q, u"Bouncy reactions & card hover motion"_q)), cfg.animReactionBounce, [](bool val) {
			CurrentConfig().animReactionBounce = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Плавное проявление медиа и баннеров"_q, u"Soft media & banner reveal"_q)), cfg.animSoftReveal, [](bool val) {
			CurrentConfig().animSoftReveal = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Пружинная кнопка «Вниз» и переходы чатов"_q, u"Spring scroll-down & chat transitions"_q)), cfg.animChatTransitions, [](bool val) {
			CurrentConfig().animChatTransitions = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Стикеры и реакции"_q, u"Stickers & Reactions"_q)));

		AddToggle(content, rpl::single(Tr(u"Показывать только добавленные стикеры"_q, u"Show only added stickers"_q)), cfg.showOnlyAddedStickers, [](bool val) {
			CurrentConfig().showOnlyAddedStickers = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Безлимитные недавние стикеры"_q, u"Unlimited recent stickers"_q)), cfg.unlimitedRecentStickers, [](bool val) {
			CurrentConfig().unlimitedRecentStickers = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отключить приветственный стикер"_q, u"Disable greeting sticker"_q)), cfg.disableGreetingSticker, [](bool val) {
			CurrentConfig().disableGreetingSticker = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Скрыть панель быстрых реакций"_q, u"Hide quick reactions bar"_q)), cfg.hideReactionsBar, [](bool val) {
			CurrentConfig().hideReactionsBar = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Скрыть реакции под сообщениями"_q, u"Hide reactions under messages"_q)), cfg.hideReactionsUnderMessage, [](bool val) {
			CurrentConfig().hideReactionsUnderMessage = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отключить анимации реакций"_q, u"Disable reaction animations"_q)), cfg.hideReactionsAnimations, [](bool val) {
			CurrentConfig().hideReactionsAnimations = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Дополнительно"_q, u"Extras"_q)));

		AddToggle(content, rpl::single(Tr(u"Показывать время с секундами"_q, u"Show timestamps with seconds"_q)), cfg.timeWithSeconds, [](bool val) {
			CurrentConfig().timeWithSeconds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Всегда отправлять фото в HD"_q, u"Always send photos in HD"_q)), cfg.alwaysSendHdPhotos, [](bool val) {
			CurrentConfig().alwaysSendHdPhotos = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Статус «в сети» в списке чатов"_q, u"Show online status in chat list"_q)), cfg.showOnlineStatusInDialogs, [](bool val) {
			CurrentConfig().showOnlineStatusInDialogs = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// ============================================================================
// 5. Subpage: Other
// ============================================================================
class PixelGramOtherSection final : public Section<PixelGramOtherSection> {
public:
	PixelGramOtherSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Другое"_q, u"Other"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Расширенные функции"_q, u"Advanced Features"_q)));

		AddToggle(content, rpl::single(Tr(u"Локальный Telegram Premium"_q, u"Local Telegram Premium"_q)), cfg.localPremium, [](bool val) {
			CurrentConfig().localPremium = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Автопроверка обновлений при запуске"_q, u"Auto-check updates on launch"_q)), cfg.autoCheckUpdates, [](bool val) {
			CurrentConfig().autoCheckUpdates = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отключить рекламу и спонсор прокси"_q, u"Disable ads & proxy sponsor"_q)), cfg.disableAds, [=](bool val) {
			CurrentConfig().disableAds = val;
			SaveConfig();
			controller()->session().promoSuggestions().invalidate();
		});

		AddToggle(content, rpl::single(Tr(u"Размытие фона медиавьювера"_q, u"Blur media viewer background"_q)), cfg.blurMediaBackground, [](bool val) {
			CurrentConfig().blurMediaBackground = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Отображать Peer ID в профиле"_q, u"Show Peer ID in profile"_q)), cfg.showPeerId, [](bool val) {
			CurrentConfig().showPeerId = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Подтверждение отправки"_q, u"Send Confirmations"_q)));

		AddToggle(content, rpl::single(Tr(u"Подтверждать отправку стикеров"_q, u"Confirm sending stickers"_q)), cfg.stickerConfirmation, [](bool val) {
			CurrentConfig().stickerConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Подтверждать отправку голосовых сообщений"_q, u"Confirm sending voice messages"_q)), cfg.voiceConfirmation, [](bool val) {
			CurrentConfig().voiceConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Подтверждать отправку видеосообщений (кружков)"_q, u"Confirm sending video messages"_q)), cfg.roundConfirmation, [](bool val) {
			CurrentConfig().roundConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Подтверждать перед звонком"_q, u"Confirm before calling"_q)), cfg.confirmCalls, [](bool val) {
			CurrentConfig().confirmCalls = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Мини-приложения (Webview)"_q, u"Mini Apps (Webview)"_q)));

		AddToggle(content, rpl::single(Tr(u"Маскировать Webview под Android"_q, u"Spoof Webview as Android"_q)), cfg.spoofWebviewAsAndroid, [](bool val) {
			CurrentConfig().spoofWebviewAsAndroid = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Увеличенная высота окна Webview"_q, u"Increased Webview window height"_q)), cfg.increaseWebviewHeight, [](bool val) {
			CurrentConfig().increaseWebviewHeight = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Увеличенная ширина окна Webview"_q, u"Increased Webview window width"_q)), cfg.increaseWebviewWidth, [](bool val) {
			CurrentConfig().increaseWebviewWidth = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Локальный прокси (WS-Proxy)"_q, u"Local Proxy (WS-Proxy)"_q)));

		AddToggle(content, rpl::single(PixelGram::I18n(u"boost_network"_q)), cfg.boostNetworkSpeed, [](bool val) {
			CurrentConfig().boostNetworkSpeed = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Встроенный TG WS-Proxy"_q, u"Built-in TG WS-Proxy"_q)), cfg.wsProxyEnabled, [](bool val) {
			CurrentConfig().wsProxyEnabled = val;
			SaveConfig();
			if (val) {
				PixelGram::WsProxy::Start();
			} else {
				PixelGram::WsProxy::Stop();
			}
		});

		AddToggle(content, rpl::single(Tr(u"Отключить TLS для встроенных CF-зеркал"_q, u"Disable TLS for built-in CF mirrors"_q)), cfg.wsProxyDisableTls, [](bool val) {
			CurrentConfig().wsProxyDisableTls = val;
			SaveConfig();
			if (CurrentConfig().wsProxyEnabled) {
				PixelGram::WsProxy::Restart();
			}
		});

		AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Статус"_q, u"Status"_q)),
			PixelGram::WsProxy::StatusValue(),
			st::settingsButtonNoIcon,
			{});

		AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Тип прокси"_q, u"Proxy type"_q)),
			rpl::single(u"MTProto"_q),
			st::settingsButtonNoIcon,
			{});

		auto portValue = content->lifetime().make_state<rpl::variable<QString>>(
			QString::number(cfg.wsProxyPort));

		const auto portBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Адрес и порт"_q, u"Host & port"_q)),
			portValue->value() | rpl::map([](const QString &p) { return u"127.0.0.1:"_q + p; }),
			st::settingsButtonNoIcon,
			{});

		portBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(Tr(u"Порт локального прокси"_q, u"Local proxy port"_q)));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(Tr(u"Порт (1-65535)"_q, u"Port (1-65535)"_q)),
					QString::number(CurrentConfig().wsProxyPort)));
				box->addButton(rpl::single(Tr(u"Сохранить"_q, u"Save"_q)), [=] {
					const auto text = input->getLastText().trimmed();
					bool ok = false;
					int port = text.toInt(&ok);
					if (ok && port > 0 && port < 65536) {
						CurrentConfig().wsProxyPort = port;
						SaveConfig();
						*portValue = QString::number(port);
						if (CurrentConfig().wsProxyEnabled) {
							PixelGram::WsProxy::Restart();
						}
						controller()->showToast(Tr(u"Порт изменён на %1"_q, u"Port changed to %1"_q).arg(port));
					}
					box->closeBox();
				});
				box->addButton(rpl::single(Tr(u"Отмена"_q, u"Cancel"_q)), [=] { box->closeBox(); });
			}));
		});

		const auto customDomainVar = content->lifetime().make_state<rpl::variable<QString>>(
			cfg.wsProxyCustomDomain.isEmpty() ? Tr(u"По умолчанию"_q, u"Default"_q) : cfg.wsProxyCustomDomain);
		const auto customDomainBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Свой домен прокси (всегда WSS)"_q, u"Custom proxy domain (always WSS)"_q)),
			customDomainVar->value(),
			st::settingsButtonNoIcon,
			{});
		customDomainBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(Tr(u"Свой домен WS-Proxy"_q, u"Custom WS-Proxy domain"_q)));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(Tr(u"proxy.example.com (пусто — по умолчанию)"_q, u"proxy.example.com (empty for default)"_q)),
					CurrentConfig().wsProxyCustomDomain));
				box->addButton(rpl::single(Tr(u"Сохранить"_q, u"Save"_q)), [=] {
					const auto dom = input->getLastText().trimmed().toLower();
					if (!IsValidWsProxyCustomDomain(dom)) {
						controller()->showToast(Tr(
							u"Некорректный домен (локальные адреса и IP запрещены)"_q,
							u"Invalid domain (local addresses and IPs are forbidden)"_q));
						return;
					}
					CurrentConfig().wsProxyCustomDomain = dom;
					SaveConfig();
					*customDomainVar = dom.isEmpty() ? Tr(u"По умолчанию"_q, u"Default"_q) : dom;
					if (CurrentConfig().wsProxyEnabled) {
						PixelGram::WsProxy::Restart();
					}
					controller()->showToast(dom.isEmpty()
						? Tr(u"Возвращены зеркала по умолчанию"_q, u"Restored default mirrors"_q)
						: Tr(u"Домен WS-Proxy сохранён"_q, u"WS-Proxy domain saved"_q));
					box->closeBox();
				});
				box->addButton(rpl::single(Tr(u"Отмена"_q, u"Cancel"_q)), [=] { box->closeBox(); });
			}));
		});

		const auto fullSecret = PixelGram::WsProxy::FullSecret();
		const auto shortSecret = (fullSecret.size() > 16)
			? (fullSecret.left(8) + u"..."_q + fullSecret.right(8))
			: fullSecret;
		const auto secretBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Секрет"_q, u"Secret"_q)),
			rpl::single(shortSecret),
			st::settingsButtonNoIcon,
			{});
		secretBtn->setClickedCallback([=] {
			// Read the secret fresh: it may have been regenerated since the
			// section was built.
			const auto secret = PixelGram::WsProxy::FullSecret();
			const auto clipboard = QGuiApplication::clipboard();
			if (!clipboard) {
				return;
			}
			clipboard->setText(secret);
			controller()->showToast(Tr(
				u"Секрет скопирован в буфер (очистится через 45 сек.)"_q,
				u"Secret copied to clipboard (clears in 45s)"_q));
			QTimer::singleShot(45000, this, [secret] {
				const auto cb = QGuiApplication::clipboard();
				if (cb && cb->text() == secret) {
					cb->clear();
				}
			});
		});

		const auto applyBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Применить прокси в Telegram"_q, u"Apply proxy in Telegram"_q)),
			st::settingsButton);
		applyBtn->setClickedCallback([=] {
			UrlClickHandler::Open(PixelGram::WsProxy::ProxyLink());
		});

		const auto copyLinkBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Скопировать ссылку tg://proxy"_q, u"Copy tg://proxy link"_q)),
			st::settingsButton);
		copyLinkBtn->setClickedCallback([=] {
			const auto link = PixelGram::WsProxy::ProxyLink();
			QGuiApplication::clipboard()->setText(link);
			controller()->showToast(Tr(u"Ссылка tg://proxy скопирована"_q, u"tg://proxy link copied"_q));
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

// Register build metadata for router navigation and back-stack
const auto kPixelGramMeta = BuildHelper({
	.id = PixelGramSection::Id(),
	.parentId = MainId(),
	.title = &tr::lng_menu_settings,
	.icon = &st::menuIconManage,
}, [](SectionBuilder &builder) {});

const auto kGhostMeta = BuildHelper({
	.id = PixelGramGhostSection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_section_privacy,
	.icon = &st::menuIconStealth,
}, [](SectionBuilder &builder) {});

const auto kSpyMeta = BuildHelper({
	.id = PixelGramSpySection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_section_privacy,
	.icon = &st::menuIconLock,
}, [](SectionBuilder &builder) {});

const auto kSpyArchiveMeta = BuildHelper({
	.id = PixelGramSpyArchiveSection::Id(),
	.parentId = PixelGramSpySection::Id(),
	.title = &tr::lng_settings_section_privacy,
	.icon = &st::menuIconLock,
}, [](SectionBuilder &builder) {});

const auto kAppearanceMeta = BuildHelper({
	.id = PixelGramAppearanceSection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_section_chat_settings,
	.icon = &st::menuIconChatBubble,
}, [](SectionBuilder &builder) {});

const auto kChatsMeta = BuildHelper({
	.id = PixelGramChatsSection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_section_chat_settings,
	.icon = &st::menuIconChatBubble,
}, [](SectionBuilder &builder) {});


// ============================================================================
// 6. Section: Link Guard
// ============================================================================
class PixelGramLinkGuardSection final : public Section<PixelGramLinkGuardSection> {
public:
	PixelGramLinkGuardSection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Link Guard (Защита ссылок)"_q, u"Link Guard"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		// 1. Checks
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Проверка ссылок"_q, u"Link Inspection"_q)));

		AddToggle(content, rpl::single(Tr(u"Проверять перед открытием"_q, u"Check links before opening"_q)), cfg.linkGuardCheckEnabled, [](bool val) {
			CurrentConfig().linkGuardCheckEnabled = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Показывать разбор: Всегда (иначе только при подозрении)"_q, u"Always show breakdown (otherwise suspicious only)"_q)), (cfg.linkGuardShowMode == 1), [](bool val) {
			CurrentConfig().linkGuardShowMode = val ? 1 : 0;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Разворачивать короткие ссылки"_q, u"Expand shortened URLs"_q)), cfg.linkGuardExpandShort, [](bool val) {
			CurrentConfig().linkGuardExpandShort = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Узнавать возраст домена (RDAP)"_q, u"Check domain age (RDAP)"_q)), cfg.linkGuardCheckAge, [](bool val) {
			CurrentConfig().linkGuardCheckAge = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 2. Anti-tracker
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Антитрекер"_q, u"Anti-Tracker"_q)));

		AddToggle(content, rpl::single(Tr(u"Чистить метки при переходе"_q, u"Strip tracking params on open"_q)), cfg.linkGuardCleanOnOpen, [](bool val) {
			CurrentConfig().linkGuardCleanOnOpen = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Чистить метки в моих сообщениях"_q, u"Strip trackers in outgoing messages"_q)), cfg.linkGuardCleanOutgoing, [](bool val) {
			CurrentConfig().linkGuardCleanOutgoing = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Агрессивная чистка (ref, si, spm, from)"_q, u"Aggressive cleaning (ref, si, spm, from)"_q)), cfg.linkGuardAggressive, [](bool val) {
			CurrentConfig().linkGuardAggressive = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 3. Database
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"База мошеннических сайтов"_q, u"Phishing & Scam Database"_q)));

		AddToggle(content, rpl::single(Tr(u"Проверять по базе мошеннических сайтов"_q, u"Check against phishing database"_q)), cfg.linkGuardUseDatabase, [](bool val) {
			CurrentConfig().linkGuardUseDatabase = val;
			SaveConfig();
		});

		const auto dbStatusBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Обновить базу"_q, u"Update database"_q)),
			rpl::single(PixelGram::LinkGuard::DatabaseStatus(false)),
			st::settingsButton,
			{ &st::menuIconManage });
		dbStatusBtn->setClickedCallback([=] {
			controller()->showToast(Tr(u"Проверяю обновления базы…"_q, u"Checking database updates…"_q));
			const auto guard = base::make_weak(controller());
			PixelGram::LinkGuard::RefreshDatabase(true, [guard](bool success, int count) {
				const auto strong = guard.get();
				if (!strong) {
					return;
				}
				if (success) {
					strong->showToast(Tr(u"База обновлена (%1 записей)"_q, u"Database updated (%1 entries)"_q).arg(count));
				} else {
					strong->showToast(Tr(u"Не удалось обновить базу"_q, u"Failed to update database"_q));
				}
			});
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 4. Whitelist
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Исключения (Доверенные домены)"_q, u"Trusted Domains (Whitelist)"_q)));

		const auto addDomainBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"+ Добавить домен в исключения"_q, u"+ Add trusted domain"_q)),
			st::settingsButton,
			{ &st::menuIconManage });
		addDomainBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(Tr(u"Новый домен"_q, u"New domain"_q)));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(u"example.com"_q)));
				box->addButton(rpl::single(Tr(u"Добавить"_q, u"Add"_q)), [=] {
					const auto dom = input->getLastText().trimmed();
					if (!dom.isEmpty()) {
						PixelGram::LinkGuard::AddWhitelistDomain(dom);
						controller()->showToast(Tr(u"%1 добавлен в исключения"_q, u"%1 added to trusted list"_q).arg(dom));
					}
					box->closeBox();
				});
				box->addButton(rpl::single(Tr(u"Отмена"_q, u"Cancel"_q)), [=] { box->closeBox(); });
			}));
		});

		for (const auto &domain : cfg.linkGuardWhitelist) {
			const auto btn = AddButtonWithLabel(
				content,
				rpl::single(domain),
				rpl::single(Tr(u"Удалить"_q, u"Remove"_q)),
				st::settingsButton,
				{ &st::menuIconDelete });
			btn->setClickedCallback([=] {
				PixelGram::LinkGuard::RemoveWhitelistDomain(domain);
				controller()->showToast(Tr(u"%1 удалён из исключений"_q, u"%1 removed from trusted list"_q).arg(domain));
			});
		}

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 5. Statistics
		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Статистика"_q, u"Statistics"_q)));

		AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Вырезано меток слежения"_q, u"Tracking parameters stripped"_q)),
			rpl::single(QString::number(cfg.linkGuardStatsCleaned)),
			st::settingsButtonNoIcon,
			{});

		AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Предупреждений показано"_q, u"Warnings shown"_q)),
			rpl::single(QString::number(cfg.linkGuardStatsWarned)),
			st::settingsButtonNoIcon,
			{});

		const auto resetStatsBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"Сбросить счётчики"_q, u"Reset counters"_q)),
			st::settingsButton,
			{ &st::menuIconDelete });
		resetStatsBtn->setClickedCallback([=] {
			PixelGram::LinkGuard::ResetStats();
			controller()->showToast(Tr(u"Счётчики сброшены"_q, u"Counters reset"_q));
		});

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

const auto kOtherMeta = BuildHelper({
	.id = PixelGramOtherSection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_advanced,
	.icon = &st::menuIconManage,
}, [](SectionBuilder &builder) {});

const auto kLinkGuardMeta = BuildHelper({
	.id = PixelGramLinkGuardSection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_section_privacy,
	.icon = &st::menuIconManage,
}, [](SectionBuilder &builder) {});

// ============================================================================
// 8. Subpage: Auto-Reply (Автоответчик)
// ============================================================================
void ShowAutoReplyRuleEditorBox(
		not_null<Window::SessionController*> controller,
		int editIndex,
		Fn<void()> onChanged) {
	const auto isNew = (editIndex < 0
		|| editIndex >= int(CurrentConfig().autoReplyRules.size()));
	const auto draft = std::make_shared<Config::AutoReplyRule>(
		isNew ? Config::AutoReplyRule{} : CurrentConfig().autoReplyRules[editIndex]);
	if (isNew) {
		draft->id = QString::number(QDateTime::currentMSecsSinceEpoch())
			+ u"_"_q
			+ QString::number(CurrentConfig().autoReplyRules.size());
		draft->enabled = true;
		draft->daysMask = 127;
	}

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(460);
		box->setTitle(rpl::single(isNew
			? Tr(u"Новое правило автоответа"_q, u"New Auto-Reply Rule"_q)
			: Tr(u"Редактировать правило"_q, u"Edit Auto-Reply Rule"_q)));

		const auto enabledCheck = box->addRow(
			object_ptr<Ui::Checkbox>(
				box,
				Tr(u"Правило активно"_q, u"Rule enabled"_q),
				draft->enabled,
				st::defaultBoxCheckbox),
			style::margins(20, 6, 20, 6));
		enabledCheck->checkedChanges() | rpl::on_next([=](bool v) {
			draft->enabled = v;
		}, box->lifetime());

		const auto nameField = box->addRow(
			object_ptr<Ui::InputField>(
				box,
				st::defaultInputField,
				rpl::single(Tr(u"Название правила (необязательно)"_q, u"Rule name (optional)"_q)),
				draft->name),
			style::margins(20, 4, 20, 6));

		const auto replyField = box->addRow(
			object_ptr<Ui::InputField>(
				box,
				st::defaultInputField,
				Ui::InputField::Mode::MultiLine,
				rpl::single(Tr(u"Текст автоответа (поддерживает {name}, {time})"_q, u"Reply text (supports {name}, {time})"_q)),
				draft->replyText),
			style::margins(20, 4, 20, 10));

		// --- Time filter ---
		Ui::AddDivider(box->verticalLayout());
		Ui::AddSkip(box->verticalLayout(), 6);

		const auto scheduleCheck = box->addRow(
			object_ptr<Ui::Checkbox>(
				box,
				Tr(u"По времени (расписание)"_q, u"By time schedule"_q),
				draft->scheduleEnabled,
				st::defaultBoxCheckbox),
			style::margins(20, 4, 20, 4));

		const auto scheduleWrap = box->addRow(
			object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
				box,
				object_ptr<Ui::VerticalLayout>(box)),
			style::margins(0, 0, 0, 4));
		const auto schedBody = scheduleWrap->entity();

		const auto startField = schedBody->add(
			object_ptr<Ui::InputField>(
				schedBody,
				st::defaultInputField,
				rpl::single(Tr(u"Начало (ЧЧ:ММ, напр. 23:00)"_q, u"Start (HH:MM, e.g. 23:00)"_q)),
				FormatAutoReplyTime(draft->startMinute)),
			style::margins(20, 2, 20, 4));
		const auto endField = schedBody->add(
			object_ptr<Ui::InputField>(
				schedBody,
				st::defaultInputField,
				rpl::single(Tr(u"Конец (ЧЧ:ММ, напр. 08:00)"_q, u"End (HH:MM, e.g. 08:00)"_q)),
				FormatAutoReplyTime(draft->endMinute)),
			style::margins(20, 2, 20, 4));

		const auto daysLabel = std::make_shared<rpl::variable<QString>>(
			FormatAutoReplyDays(draft->daysMask));
		const auto daysBtn = AddButtonWithLabel(
			schedBody,
			rpl::single(Tr(u"Дни недели"_q, u"Days of week"_q)),
			daysLabel->value(),
			st::settingsButtonNoIcon);
		const auto daysMenu = box->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		daysBtn->setClickedCallback([=] {
			*daysMenu = base::make_unique_q<Ui::PopupMenu>(daysBtn, st::popupMenuWithIcons);
			auto setPreset = [=](int mask) {
				draft->daysMask = mask;
				*daysLabel = FormatAutoReplyDays(mask);
			};
			(*daysMenu)->addAction(Tr(u"Каждый день"_q, u"Every day"_q), [=] { setPreset(127); });
			(*daysMenu)->addAction(Tr(u"Будни (Пн–Пт)"_q, u"Weekdays (Mon–Fri)"_q), [=] { setPreset(31); });
			(*daysMenu)->addAction(Tr(u"Выходные (Сб–Вс)"_q, u"Weekends (Sat–Sun)"_q), [=] { setPreset(96); });
			static const char *kRu[] = { "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье" };
			static const char *kEn[] = { "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday" };
			const auto ru = IsRussian();
			for (int i = 0; i < 7; ++i) {
				const auto bit = 1 << i;
				const auto active = (draft->daysMask & bit) != 0;
				const auto prefix = active ? u"✓ "_q : u"   "_q;
				(*daysMenu)->addAction(
					prefix + QString::fromUtf8(ru ? kRu[i] : kEn[i]),
					[=] {
						int next = draft->daysMask ^ bit;
						if ((next & 127) == 0) next = 127;
						setPreset(next);
					});
			}
			(*daysMenu)->popup(QCursor::pos());
		});

		scheduleWrap->toggle(draft->scheduleEnabled, anim::type::instant);
		scheduleCheck->checkedChanges() | rpl::on_next([=](bool v) {
			draft->scheduleEnabled = v;
			scheduleWrap->toggle(v, anim::type::normal);
		}, box->lifetime());

		// --- User filter ---
		Ui::AddDivider(box->verticalLayout());
		Ui::AddSkip(box->verticalLayout(), 6);

		const auto userModeName = [](int mode) {
			if (mode == 1) return Tr(u"Только указанные"_q, u"Only listed users"_q);
			if (mode == 2) return Tr(u"Кроме указанных"_q, u"Except listed users"_q);
			return Tr(u"Все личные чаты"_q, u"All private chats"_q);
		};
		const auto userModeVal = std::make_shared<rpl::variable<QString>>(
			userModeName(draft->userMode));
		const auto userModeBtn = AddButtonWithLabel(
			box->verticalLayout(),
			rpl::single(Tr(u"Кому отвечать"_q, u"Target users"_q)),
			userModeVal->value(),
			st::settingsButtonNoIcon);

		const auto usersWrap = box->addRow(
			object_ptr<Ui::SlideWrap<Ui::InputField>>(
				box,
				object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					Ui::InputField::Mode::MultiLine,
					rpl::single(Tr(u"@username или ID через запятую"_q, u"@username or user ID, comma-separated"_q)),
					draft->users)),
			style::margins(20, 2, 20, 6));
		usersWrap->toggle(draft->userMode != 0, anim::type::instant);

		const auto userMenu = box->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		userModeBtn->setClickedCallback([=] {
			*userMenu = base::make_unique_q<Ui::PopupMenu>(userModeBtn, st::popupMenuWithIcons);
			for (int m = 0; m <= 2; ++m) {
				(*userMenu)->addAction(userModeName(m), [=] {
					draft->userMode = m;
					*userModeVal = userModeName(m);
					usersWrap->toggle(m != 0, anim::type::normal);
				});
			}
			(*userMenu)->popup(QCursor::pos());
		});

		// --- Content filter ---
		Ui::AddDivider(box->verticalLayout());
		Ui::AddSkip(box->verticalLayout(), 6);

		const auto matchModeName = [](int mode) {
			if (mode == 1) return Tr(u"Содержит слова"_q, u"Contains keywords"_q);
			if (mode == 2) return Tr(u"Точное совпадение"_q, u"Exact match"_q);
			return Tr(u"Любое сообщение"_q, u"Any message"_q);
		};
		const auto matchModeVal = std::make_shared<rpl::variable<QString>>(
			matchModeName(draft->matchMode));
		const auto matchModeBtn = AddButtonWithLabel(
			box->verticalLayout(),
			rpl::single(Tr(u"По содержанию"_q, u"By content"_q)),
			matchModeVal->value(),
			st::settingsButtonNoIcon);

		const auto kwWrap = box->addRow(
			object_ptr<Ui::SlideWrap<Ui::InputField>>(
				box,
				object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					Ui::InputField::Mode::MultiLine,
					rpl::single(Tr(u"Ключевые слова через запятую (напр. привет, прайс)"_q, u"Keywords, comma-separated (e.g. hi, price)"_q)),
					draft->keywords)),
			style::margins(20, 2, 20, 8));
		kwWrap->toggle(draft->matchMode != 0, anim::type::instant);

		const auto matchMenu = box->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		matchModeBtn->setClickedCallback([=] {
			*matchMenu = base::make_unique_q<Ui::PopupMenu>(matchModeBtn, st::popupMenuWithIcons);
			for (int m = 0; m <= 2; ++m) {
				(*matchMenu)->addAction(matchModeName(m), [=] {
					draft->matchMode = m;
					*matchModeVal = matchModeName(m);
					kwWrap->toggle(m != 0, anim::type::normal);
				});
			}
			(*matchMenu)->popup(QCursor::pos());
		});

		if (!isNew) {
			box->addLeftButton(rpl::single(Tr(u"Удалить"_q, u"Delete"_q)), [=] {
				auto &rules = CurrentConfig().autoReplyRules;
				if (editIndex >= 0 && editIndex < int(rules.size())) {
					rules.erase(rules.begin() + editIndex);
					SaveConfig();
					if (onChanged) onChanged();
				}
				box->closeBox();
			});
		}

		box->addButton(rpl::single(Tr(u"Сохранить"_q, u"Save"_q)), [=] {
			const auto replyText = replyField->getLastText().trimmed();
			if (replyText.isEmpty()) {
				controller->showToast(Tr(u"Введите текст автоответа"_q, u"Enter auto-reply text"_q));
				return;
			}
			draft->name = nameField->getLastText().trimmed();
			draft->replyText = replyText;
			draft->startMinute = ParseAutoReplyTime(startField->getLastText(), draft->startMinute);
			draft->endMinute = ParseAutoReplyTime(endField->getLastText(), draft->endMinute);
			draft->users = usersWrap->entity()->getLastText().trimmed();
			draft->keywords = kwWrap->entity()->getLastText().trimmed();

			auto &rules = CurrentConfig().autoReplyRules;
			if (isNew) {
				rules.push_back(*draft);
			} else if (editIndex >= 0 && editIndex < int(rules.size())) {
				rules[editIndex] = *draft;
			}
			SaveConfig();
			if (onChanged) onChanged();
			box->closeBox();
		});
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

class PixelGramAutoReplySection final : public Section<PixelGramAutoReplySection> {
public:
	PixelGramAutoReplySection(QWidget *parent, not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Автоответчик"_q, u"Auto-Reply"_q));
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Основные настройки"_q, u"General"_q)));

		AddToggle(content, rpl::single(Tr(u"Включить автоответчик"_q, u"Enable Auto-Reply"_q)), cfg.autoReplyEnabled, [](bool val) {
			CurrentConfig().autoReplyEnabled = val;
			SaveConfig();
		});

		const auto cooldownText = [](int mins) {
			if (mins <= 0) return Tr(u"Без паузы"_q, u"No cooldown"_q);
			if (mins < 60) return Tr(u"%1 мин"_q, u"%1 min"_q).arg(mins);
			return Tr(u"%1 ч"_q, u"%1 h"_q).arg(mins / 60);
		};
		const auto cooldownVal = std::make_shared<rpl::variable<QString>>(cooldownText(cfg.autoReplyCooldownMinutes));
		const auto cooldownBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Пауза между ответами (на чат)"_q, u"Cooldown per chat"_q)),
			cooldownVal->value(),
			st::settingsButtonNoIcon);
		const auto cooldownMenu = content->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		cooldownBtn->setClickedCallback([=] {
			*cooldownMenu = base::make_unique_q<Ui::PopupMenu>(cooldownBtn, st::popupMenuWithIcons);
			for (const int mins : { 0, 1, 5, 10, 30, 60, 180, 720, 1440 }) {
				(*cooldownMenu)->addAction(cooldownText(mins), [=] {
					CurrentConfig().autoReplyCooldownMinutes = mins;
					SaveConfig();
					*cooldownVal = cooldownText(mins);
				});
			}
			(*cooldownMenu)->popup(QCursor::pos());
		});

		const auto delayText = [](int sec) {
			if (sec <= 0) return Tr(u"Мгновенно"_q, u"Instant"_q);
			return Tr(u"%1 сек"_q, u"%1 sec"_q).arg(sec);
		};
		const auto delayVal = std::make_shared<rpl::variable<QString>>(delayText(cfg.autoReplyDelaySeconds));
		const auto delayBtn = AddButtonWithLabel(
			content,
			rpl::single(Tr(u"Задержка перед отправкой"_q, u"Reply delay"_q)),
			delayVal->value(),
			st::settingsButtonNoIcon);
		const auto delayMenu = content->lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();
		delayBtn->setClickedCallback([=] {
			*delayMenu = base::make_unique_q<Ui::PopupMenu>(delayBtn, st::popupMenuWithIcons);
			for (const int sec : { 0, 1, 2, 3, 5, 10, 15 }) {
				(*delayMenu)->addAction(delayText(sec), [=] {
					CurrentConfig().autoReplyDelaySeconds = sec;
					SaveConfig();
					*delayVal = delayText(sec);
				});
			}
			(*delayMenu)->popup(QCursor::pos());
		});

		AddToggle(content, rpl::single(Tr(u"Отвечать цитатой на сообщение"_q, u"Quote triggering message"_q)), cfg.autoReplyQuoteMessage, [](bool val) {
			CurrentConfig().autoReplyQuoteMessage = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Игнорировать ботов"_q, u"Ignore bots"_q)), cfg.autoReplyIgnoreBots, [](bool val) {
			CurrentConfig().autoReplyIgnoreBots = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(Tr(u"Игнорировать чаты без звука"_q, u"Ignore muted chats"_q)), cfg.autoReplyIgnoreMuted, [](bool val) {
			CurrentConfig().autoReplyIgnoreMuted = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(Tr(u"Правила автоответа"_q, u"Auto-Reply Rules"_q)));

		const auto rulesHost = content->add(object_ptr<Ui::VerticalLayout>(content));
		const auto rebuildRules = std::make_shared<Fn<void()>>();
		*rebuildRules = [=] {
			while (rulesHost->count() > 0) {
				delete rulesHost->widgetAt(0);
			}
			const auto &rules = CurrentConfig().autoReplyRules;
			if (rules.empty()) {
				rulesHost->add(
					object_ptr<Ui::FlatLabel>(
						rulesHost,
						rpl::single(Tr(
							u"Правил пока нет. Нажмите «Добавить правило», чтобы настроить автоответ по времени, пользователям или ключевым словам."_q,
							u"No rules yet. Click \"Add rule\" to set up auto-replies by schedule, users, or keywords."_q)),
						st::boxDividerLabel),
					style::margins(22, 6, 22, 10));
			} else {
				const auto cardMargin = style::margins(16, 4, 16, 4);
				const auto group = rulesHost->add(
					object_ptr<PgCardGroup>(rulesHost, QString()),
					cardMargin);
				for (int i = 0; i < int(rules.size()); ++i) {
					const auto &r = rules[i];
					const auto title = !r.name.trimmed().isEmpty()
						? r.name.trimmed()
						: r.replyText.trimmed().left(36);
					const auto subtitle = FormatAutoReplyRuleSummary(r)
						+ u" • "_q
						+ r.replyText.trimmed().left(42);
					const auto badge = r.enabled
						? Tr(u"Вкл"_q, u"On"_q)
						: Tr(u"Выкл"_q, u"Off"_q);
					group->addRow(
						st::menuIconForward,
						title,
						subtitle,
						badge,
						[=] {
							ShowAutoReplyRuleEditorBox(controller(), i, [=] {
								(*rebuildRules)();
							});
						},
						r.enabled ? 4 : 12);
				}
				group->finish();
			}
			rulesHost->resizeToWidth(content->width());
			content->resizeToWidth(width());
		};

		const auto addRuleBtn = AddButtonWithIcon(
			content,
			rpl::single(Tr(u"+ Добавить правило"_q, u"+ Add rule"_q)),
			st::settingsButton,
			{ &st::menuIconForward });
		addRuleBtn->setClickedCallback([=] {
			ShowAutoReplyRuleEditorBox(controller(), -1, [=] {
				(*rebuildRules)();
			});
		});

		(*rebuildRules)();

		Ui::AddSkip(content, 8);
		Ui::AddDividerText(
			content,
			rpl::single(Tr(
				u"Автоответчик работает в личных чатах (ЛС), пока PixelGram запущен. Правила проверяются сверху вниз — срабатывает первое подходящее. Поддерживаются переменные {name} (имя собеседника) и {time} (текущее время)."_q,
				u"Auto-Reply works in private chats while PixelGram is running. Rules are checked top-to-bottom and the first match replies. Supports {name} (sender name) and {time} (current time) placeholders."_q)));

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);
	}
};

const auto kAutoReplyMeta = BuildHelper({
	.id = PixelGramAutoReplySection::Id(),
	.parentId = PixelGramSection::Id(),
	.title = &tr::lng_settings_advanced,
	.icon = &st::menuIconForward,
}, [](SectionBuilder &builder) {});

} // namespace

Type PixelGramId() {
	return PixelGramSection::Id();
}

Type PixelGramGhostId() {
	return PixelGramGhostSection::Id();
}

Type PixelGramSpyId() {
	return PixelGramSpySection::Id();
}

Type PixelGramSpyArchiveId() {
	return PixelGramSpyArchiveSection::Id();
}

Type PixelGramAppearanceId() {
	return PixelGramAppearanceSection::Id();
}

Type PixelGramChatsId() {
	return PixelGramChatsSection::Id();
}

Type PixelGramOtherId() {
	return PixelGramOtherSection::Id();
}

Type PixelGramLinkGuardId() {
	return PixelGramLinkGuardSection::Id();
}

Type PixelGramAutoReplyId() {
	return PixelGramAutoReplySection::Id();
}

QString PixelGramSectionSubtitle(Type sectionId) {
	if (sectionId == PixelGramGhostId()) {
		return Tr(u"PixelGram > Призрак (Невидимка)"_q, u"PixelGram > Ghost Mode"_q);
	} else if (sectionId == PixelGramSpyId()) {
		return Tr(u"PixelGram > Шпион"_q, u"PixelGram > Spy Mode"_q);
	} else if (sectionId == PixelGramSpyArchiveId()) {
		return Tr(u"PixelGram > Шпион > Архив удалённых"_q, u"PixelGram > Spy > Deleted Archive"_q);
	} else if (sectionId == PixelGramAppearanceId()) {
		return Tr(u"PixelGram > Темы и вид"_q, u"PixelGram > Appearance & Themes"_q);
	} else if (sectionId == PixelGramChatsId()) {
		return Tr(u"PixelGram > Чаты и сообщения"_q, u"PixelGram > Chats & Messages"_q);
	} else if (sectionId == PixelGramAutoReplyId()) {
		return Tr(u"PixelGram > Автоответчик"_q, u"PixelGram > Auto-Reply"_q);
	} else if (sectionId == PixelGramLinkGuardId()) {
		return Tr(u"PixelGram > Link Guard"_q, u"PixelGram > Link Guard"_q);
	} else if (sectionId == PixelGramPluginsId()) {
		return Tr(u"PixelGram > Плагины"_q, u"PixelGram > Plugins"_q);
	} else if (sectionId == PixelGramOtherId()) {
		return Tr(u"PixelGram > Прокси и прочее"_q, u"PixelGram > Proxy & Other"_q);
	}
	return u"PixelGram"_q;
}

bool PixelGramHandleSearchAction(
		not_null<Window::SessionController*> controller,
		const QString &controlId) {
	if (controlId == u"pg/action/configs"_q) {
		ShowConfigsBox(controller);
		return true;
	} else if (controlId == u"pg/action/updates"_q) {
		PixelGram::CheckForUpdatesInteractive(controller, true);
		return true;
	} else if (controlId == u"pg/action/support"_q) {
		PixelGram::ShowSupportProjectBox(controller);
		return true;
	} else if (controlId == u"pg/action/banner"_q) {
		PixelGram::ShowProfileBannerBox(controller, controller->session().userId().bare);
		return true;
	}
	return false;
}

std::vector<Builder::SearchEntry> PixelGramSearchEntries() {
	std::vector<Builder::SearchEntry> out;
	out.reserve(100);
	const auto add = [&](
			const QString &id,
			const QString &titleRu,
			const QString &titleEn,
			Type section,
			const style::icon &icon,
			std::initializer_list<QString> kw) {
		QStringList keywords;
		keywords.reserve(int(kw.size()) + 3);
		keywords.push_back(u"pixelgram"_q);
		keywords.push_back(titleRu);
		keywords.push_back(titleEn);
		for (const auto &k : kw) {
			keywords.push_back(k);
		}
		out.push_back(Builder::SearchEntry{
			.id = id,
			.title = Tr(titleRu, titleEn),
			.keywords = std::move(keywords),
			.section = section,
			.icon = IconDescriptor{ &icon },
		});
	};

	// --- Hub & Top-Level Actions ---
	add(u"pg/hub/root"_q, u"Настройки PixelGram"_q, u"PixelGram Settings"_q, PixelGramId(), st::menuIconTune,
		{ u"мод"_q, u"пиксельграм"_q, u"настройки мода"_q, u"mod"_q });
	add(u"pg/action/configs"_q, u"Конфиги и сброс (Экспорт / Импорт JSON)"_q, u"Configs & Reset (Export / Import JSON)"_q, PixelGramId(), st::menuIconTune,
		{ u"конфиг"_q, u"экспорт"_q, u"импорт"_q, u"сброс"_q, u"сбросить"_q, u"бэкап"_q, u"резервная копия"_q, u"json"_q, u"config"_q, u"export"_q, u"import"_q, u"reset"_q, u"backup"_q });
	add(u"pg/action/updates"_q, u"Обновления PixelGram"_q, u"PixelGram Updates"_q, PixelGramId(), st::menuIconRestore,
		{ u"обновление"_q, u"обновиться"_q, u"версия"_q, u"github"_q, u"update"_q, u"version"_q, u"release"_q });
	add(u"pg/action/support"_q, u"Поддержать PixelGram (Саппортер / Донат)"_q, u"Support PixelGram (Supporter / Donate)"_q, PixelGramId(), st::menuIconInfo,
		{ u"донат"_q, u"поддержать"_q, u"саппортер"_q, u"спонсор"_q, u"эксклюзивные баннеры"_q, u"donate"_q, u"supporter"_q, u"donor"_q });

	// --- Ghost Mode (Невидимка / Призрак) ---
	add(u"pg/ghost/section"_q, u"Призрак (Режим невидимки)"_q, u"Ghost Mode"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"невидимка"_q, u"призрак"_q, u"инкогнито"_q, u"ghost"_q, u"incognito"_q, u"stealth"_q });
	add(u"pg/ghost/master"_q, u"Включить режим призрака (всё сразу)"_q, u"Enable Ghost Mode (all options)"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"призрак"_q, u"невидимка"_q, u"быстрое управление"_q, u"всё сразу"_q, u"ghost"_q, u"all"_q });
	add(u"pg/ghost/online"_q, u"Не передавать статус «В сети»"_q, u"Don't send online status"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"онлайн"_q, u"в сети"_q, u"статус"_q, u"скрыть онлайн"_q, u"online"_q, u"offline"_q });
	add(u"pg/ghost/typing"_q, u"Скрывать статус набора текста"_q, u"Hide typing indicator"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"печатает"_q, u"набор текста"_q, u"typing"_q, u"скрыть набор"_q });
	add(u"pg/ghost/read"_q, u"Не отмечать сообщения прочитанными"_q, u"Don't mark messages as read"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"не читать"_q, u"прочитано"_q, u"галочки"_q, u"чтение"_q, u"read"_q, u"unread"_q });
	add(u"pg/ghost/stories"_q, u"Не отмечать истории просмотренными"_q, u"Don't mark stories as viewed"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"истории"_q, u"сторис"_q, u"просмотр историй"_q, u"stories"_q, u"story"_q });
	add(u"pg/ghost/mark_after_send"_q, u"Отмечать прочитанным при отправке сообщения"_q, u"Mark read after sending message"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"прочитать после отправки"_q, u"отправка"_q, u"mark read"_q, u"after action"_q });
	add(u"pg/ghost/go_offline"_q, u"Автоматически переходить в офлайн"_q, u"Go offline automatically"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"офлайн"_q, u"автоофлайн"_q, u"offline"_q, u"auto offline"_q });
	add(u"pg/ghost/story_alert"_q, u"Предупреждать перед открытием историй"_q, u"Warn before opening stories"_q, PixelGramGhostId(), st::menuIconStealth,
		{ u"предупреждение"_q, u"истории"_q, u"сторис"_q, u"story alert"_q, u"warn"_q });

	// --- Spy Mode (Шпион / Анти-удаление) ---
	add(u"pg/spy/section"_q, u"Шпион (Анти-удаление и архив)"_q, u"Spy Mode (Anti-Delete & Archive)"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"шпион"_q, u"антиудаление"_q, u"удалённые"_q, u"spy"_q, u"anti-delete"_q });
	add(u"pg/spy/antidelete"_q, u"Анти-удаление сообщений"_q, u"Anti-delete messages"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"удаление"_q, u"удаленные"_q, u"удалённые"_q, u"сохранять удалённые"_q, u"antidelete"_q, u"deleted"_q });
	add(u"pg/spy/mark"_q, u"Метка удалённых сообщений"_q, u"Deleted message mark"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"метка"_q, u"текст удалено"_q, u"корзина"_q, u"своя метка"_q, u"mark"_q, u"trash"_q });
	add(u"pg/spy/mark_color"_q, u"Цвет метки удалённых"_q, u"Deleted mark color"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"цвет метки"_q, u"удалённые"_q, u"mark color"_q });
	add(u"pg/spy/translucent"_q, u"Полупрозрачность удалённых сообщений"_q, u"Translucent deleted messages"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"полупрозрачность"_q, u"прозрачность"_q, u"удалённые"_q, u"translucent"_q, u"opacity"_q });
	add(u"pg/spy/revisions"_q, u"Сохранять историю изменений (редакции)"_q, u"Save message edit history"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"история редактирования"_q, u"редакции"_q, u"изменения"_q, u"edit history"_q, u"revisions"_q });
	add(u"pg/spy/bypass"_q, u"Обход запрета копирования и пересылки"_q, u"Bypass copy & forward restrictions"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"копирование"_q, u"пересылка"_q, u"защита контента"_q, u"запрет сохранения"_q, u"bypass"_q, u"forward"_q, u"copy"_q });
	add(u"pg/spy/peer_id"_q, u"Отображать Peer ID в профиле"_q, u"Show Peer ID in profile"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"id"_q, u"айди"_q, u"peer id"_q, u"user id"_q, u"профиль"_q });
	add(u"pg/spy/archive"_q, u"Архив удалённых сообщений"_q, u"Deleted Messages Archive"_q, PixelGramSpyArchiveId(), st::menuIconLock,
		{ u"архив"_q, u"база удалённых"_q, u"история удалённых"_q, u"archive"_q, u"deleted archive"_q });
	add(u"pg/spy/autoclean"_q, u"Автоочистка архива удалённых"_q, u"Archive auto-clean"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"автоочистка"_q, u"очистка архива"_q, u"7 дней"_q, u"30 дней"_q, u"90 дней"_q, u"auto clean"_q });
	add(u"pg/spy/export_import"_q, u"Экспорт / импорт / очистка архива удалённых"_q, u"Export / Import / Clear deleted archive"_q, PixelGramSpyId(), st::menuIconLock,
		{ u"экспорт архива"_q, u"импорт архива"_q, u"очистить архив"_q, u"json"_q });

	// --- Appearance & Themes (Кастом / Темы и вид) ---
	add(u"pg/appearance/section"_q, u"Кастом (Темы и внешний вид)"_q, u"Appearance & Themes"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"кастом"_q, u"темы"_q, u"внешний вид"_q, u"дизайн"_q, u"material"_q, u"m3"_q, u"appearance"_q, u"theme"_q });
	add(u"pg/action/banner"_q, u"Баннер профиля PixelGram"_q, u"PixelGram Profile Banner"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"баннер"_q, u"шапка профиля"_q, u"гиф"_q, u"видео баннер"_q, u"узор"_q, u"banner"_q, u"gif"_q, u"mp4"_q });
	add(u"pg/appearance/badge"_q, u"Значок PixelGram рядом с ником"_q, u"Show PixelGram badge next to name"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"значок"_q, u"бейдж"_q, u"ник"_q, u"badge"_q, u"icon"_q });
	add(u"pg/appearance/design"_q, u"Дизайн интерфейса (Material Design / Telegram)"_q, u"Interface design (Material Design / Classic)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"дизайн"_q, u"материал"_q, u"обычный"_q, u"классический"_q, u"material design"_q, u"classic"_q });
	add(u"pg/appearance/comp_settings"_q, u"Компоненты: Настройки (карточки Material)"_q, u"Components: Settings (Material cards)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"карточки настроек"_q, u"настройки material"_q, u"components"_q });
	add(u"pg/appearance/comp_chatlist"_q, u"Компоненты: Список чатов (карточки Material)"_q, u"Components: Chat list (Material cards)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"список чатов"_q, u"диалоги"_q, u"карточки чатов"_q, u"chat list"_q });
	add(u"pg/appearance/comp_chats"_q, u"Компоненты: Чаты и поле ввода (Material)"_q, u"Components: Chats & input bar (Material)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"поле ввода"_q, u"чаты material"_q, u"input bar"_q });
	add(u"pg/appearance/comp_profile"_q, u"Компоненты: Профиль и боковые панели (Material)"_q, u"Components: Profile & side panels (Material)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"профиль"_q, u"боковая панель"_q, u"profile"_q });
	add(u"pg/appearance/comp_sidebar"_q, u"Компоненты: Папки и боковая панель (Material)"_q, u"Components: Folders & sidebar (Material)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"папки"_q, u"сайдбар"_q, u"folders"_q, u"sidebar"_q });
	add(u"pg/appearance/comp_qr"_q, u"Компоненты: QR-код (Material Expressive)"_q, u"Components: QR code (Material Expressive)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"qr"_q, u"кьюар"_q, u"код"_q });
	add(u"pg/appearance/comp_palette"_q, u"Компоненты: Палитра Material You"_q, u"Components: Material You palette"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"компоненты"_q, u"палитра"_q, u"material you"_q, u"цвета"_q, u"palette"_q });
	add(u"pg/appearance/themes"_q, u"Темы Material 3 (схема цветов)"_q, u"Material 3 Themes (color scheme)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"темы"_q, u"схема"_q, u"tonal"_q, u"vibrant"_q, u"expressive"_q, u"monochrome"_q, u"rainbow"_q, u"цветовая схема"_q });
	add(u"pg/appearance/contrast"_q, u"Контрастность М3"_q, u"M3 Contrast"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"контраст"_q, u"контрастность"_q, u"contrast"_q, u"m3"_q });
	add(u"pg/appearance/accent"_q, u"Цвет акцента (своя палитра HEX)"_q, u"Accent color (custom HEX palette)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"акцент"_q, u"цвет"_q, u"hex"_q, u"палитра"_q, u"accent"_q, u"seed"_q, u"color"_q });
	add(u"pg/appearance/avatar_shape"_q, u"Форма аватарок Material 3"_q, u"Material 3 Avatar Shape"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"аватар"_q, u"аватарки"_q, u"форма"_q, u"круг"_q, u"сквиркл"_q, u"печенье"_q, u"цветок"_q, u"клевер"_q, u"шестиугольник"_q, u"радиус"_q, u"угол"_q, u"squircle"_q, u"cookie"_q, u"sunflower"_q, u"clover"_q, u"hexagon"_q, u"avatar"_q });
	add(u"pg/appearance/chat_bg"_q, u"Фон чата (обои, узор, картинка)"_q, u"Chat background (wallpaper, pattern, image)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"фон"_q, u"обои"_q, u"картинка"_q, u"градиент"_q, u"сетка"_q, u"wallpaper"_q, u"background"_q });
	add(u"pg/appearance/snow_chat"_q, u"Частицы на фоне чата (Снег, Сакура, Матрица, Дождь, Листья)"_q, u"Chat particles (Snow, Sakura, Matrix, Rain, Leaves)"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"снег"_q, u"снежинки"_q, u"сакура"_q, u"матрица"_q, u"дождь"_q, u"листья"_q, u"частицы"_q, u"зима"_q, u"snow"_q, u"sakura"_q, u"matrix"_q, u"rain"_q, u"leaves"_q, u"particles"_q });
	add(u"pg/appearance/snow_dialogs"_q, u"Снежинки в списке чатов"_q, u"Snowfall in chat list"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"снег"_q, u"снежинки"_q, u"список чатов"_q, u"snow"_q, u"dialogs"_q });
	add(u"pg/appearance/disable_custom_bg"_q, u"Отключить кастомные фоны чатов"_q, u"Disable custom chat wallpapers"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"кастомные фоны"_q, u"обои собеседника"_q, u"wallpapers"_q });
	add(u"pg/appearance/hide_emoji_status"_q, u"Скрывать эмодзи-статусы пользователей"_q, u"Hide user emoji statuses"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"эмодзи статус"_q, u"статусы"_q, u"премиум статусы"_q, u"emoji status"_q });
	add(u"pg/appearance/monospace"_q, u"Моноширинный шрифт сообщений"_q, u"Monospace message font"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"шрифт"_q, u"моноширинный"_q, u"roboto mono"_q, u"font"_q, u"monospace"_q });
	add(u"pg/appearance/hide_all_chats"_q, u"Скрыть вкладку «Все чаты»"_q, u"Hide \"All Chats\" tab"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"все чаты"_q, u"вкладка"_q, u"папки"_q, u"all chats"_q, u"folder"_q });
	add(u"pg/appearance/mono_tray"_q, u"Монохромная иконка в трее"_q, u"Monochrome tray icon"_q, PixelGramAppearanceId(), st::menuIconPalette,
		{ u"трей"_q, u"иконка в трее"_q, u"монохром"_q, u"tray"_q, u"monochrome"_q });

	// --- Chats & Messages (Чаты и сообщения) ---
	add(u"pg/chats/section"_q, u"Чаты и сообщения"_q, u"Chats & Messages"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"чаты"_q, u"сообщения"_q, u"пузыри"_q, u"анимации"_q, u"chats"_q, u"messages"_q });
	add(u"pg/chats/bubble_radius"_q, u"Радиус скругления пузырей сообщений"_q, u"Bubble corner radius"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"пузыри"_q, u"скругление"_q, u"радиус"_q, u"bubble"_q, u"radius"_q });
	add(u"pg/chats/remove_tail"_q, u"Отключить хвостик у сообщений"_q, u"Remove message bubble tails"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"хвостик"_q, u"хвосты"_q, u"пузыри"_q, u"tail"_q });
	add(u"pg/chats/hide_share"_q, u"Скрыть стрелку пересылки рядом с сообщением"_q, u"Hide side share button next to messages"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"стрелка пересылки"_q, u"переслать"_q, u"поделиться"_q, u"share"_q, u"forward"_q });
	add(u"pg/chats/colorful_replies"_q, u"Отключить цветные цитаты и ответы"_q, u"Disable colorful replies & quotes"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"цитаты"_q, u"ответы"_q, u"цветные ответы"_q, u"replies"_q, u"quotes"_q });
	add(u"pg/chats/auto_spoilers"_q, u"Автораскрытие скрытых сообщений (спойлеры)"_q, u"Auto-reveal spoilers"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"спойлер"_q, u"спойлеры"_q, u"скрытый текст"_q, u"автораскрытие"_q, u"spoiler"_q });
	add(u"pg/chats/unlimited_pins"_q, u"Бесконечные закрепы чатов"_q, u"Unlimited pinned chats"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"закреп"_q, u"закрепы"_q, u"закреплённые"_q, u"безлимитные закрепы"_q, u"pin"_q, u"pinned"_q });
	add(u"pg/chats/streaks"_q, u"Огоньки в ЛС (стрики дней общения)"_q, u"DM chat streaks"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"огоньки"_q, u"огонёк"_q, u"стрик"_q, u"стрики"_q, u"дни общения"_q, u"streak"_q, u"fire"_q });
	add(u"pg/chats/menu_shot"_q, u"Контекстное меню: Снимок сообщения"_q, u"Context menu: Message screenshot"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"скриншот"_q, u"снимок"_q, u"меню"_q, u"screenshot"_q, u"message shot"_q });
	add(u"pg/chats/menu_reactions"_q, u"Контекстное меню: Список реакций"_q, u"Context menu: Reactions list"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"список реакций"_q, u"меню"_q, u"reactions"_q });
	add(u"pg/chats/menu_views"_q, u"Контекстное меню: Просмотры сообщения"_q, u"Context menu: Message views"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"просмотры"_q, u"меню"_q, u"views"_q });
	add(u"pg/chats/menu_hide_local"_q, u"Контекстное меню: Скрыть локально"_q, u"Context menu: Hide locally"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"скрыть локально"_q, u"меню"_q, u"hide locally"_q });
	add(u"pg/chats/menu_author_msgs"_q, u"Контекстное меню: Сообщения автора"_q, u"Context menu: Author's messages"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"сообщения автора"_q, u"меню"_q, u"author"_q });
	add(u"pg/chats/gift_btn"_q, u"Отображать кнопку подарка"_q, u"Show gift button"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"подарок"_q, u"кнопка подарка"_q, u"поле ввода"_q, u"gift"_q });
	add(u"pg/chats/voice_btn"_q, u"Отображать кнопку записи голоса"_q, u"Show voice record button"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"голос"_q, u"голосовые"_q, u"микрофон"_q, u"кружок"_q, u"voice"_q });
	add(u"pg/chats/ui_sounds"_q, u"Звуки интерфейса (UI Sound Effects)"_q, u"UI sound effects"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"звук"_q, u"звуки"_q, u"эффекты"_q, u"sound"_q, u"audio"_q });
	add(u"pg/chats/hide_voice_transcription"_q, u"Скрывать расшифровку ГС и кружков в списке чатов"_q, u"Hide voice & video note transcription in chat list"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"гс"_q, u"голосовые"_q, u"кружки"_q, u"расшифровка"_q, u"транскрипция"_q, u"список чатов"_q, u"voice"_q, u"transcription"_q, u"video message"_q });
	add(u"pg/chats/voice_morph"_q, u"Анимация морфинга кнопки записи (M3)"_q, u"Voice button morph animation (M3)"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"морфинг"_q, u"анимация"_q, u"кнопка записи"_q, u"morph"_q });
	add(u"pg/chats/typing_anim"_q, u"Анимация набора и стирания текста"_q, u"Fluid typing & erase animation"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"набор"_q, u"стирание"_q, u"текст"_q, u"анимация"_q, u"fluid typing"_q });
	add(u"pg/chats/animtou"_q, u"Анимированные касания (AnimTou)"_q, u"Fluid touch ripples (AnimTou)"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"касания"_q, u"волны"_q, u"клики"_q, u"animtou"_q, u"ripple"_q });
	add(u"pg/chats/smooth_scroll"_q, u"Плавный инерционный скролл колёсиком"_q, u"Smooth inertial mouse-wheel scroll"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"скролл"_q, u"прокрутка"_q, u"колёсико"_q, u"колесико"_q, u"инерция"_q, u"плавный"_q, u"smooth scroll"_q, u"inertial"_q });
	add(u"pg/chats/sliding_pill"_q, u"Плавный переезд индикатора папок"_q, u"Sliding folder pill indicator"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"индикатор папок"_q, u"палочка"_q, u"папки"_q, u"анимация"_q, u"sliding pill"_q });
	add(u"pg/chats/spring_msgs"_q, u"Пружинное появление сообщений"_q, u"Spring message pop-in"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"пружина"_q, u"появление сообщений"_q, u"анимация"_q, u"spring"_q });
	add(u"pg/chats/reaction_bounce"_q, u"Живые реакции и отклик карточек"_q, u"Bouncy reactions & card hover motion"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"живые реакции"_q, u"отклик карточек"_q, u"анимация"_q, u"bounce"_q });
	add(u"pg/chats/soft_reveal"_q, u"Плавное проявление медиа и баннеров"_q, u"Soft media & banner reveal"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"проявление"_q, u"медиа"_q, u"баннеры"_q, u"анимация"_q, u"soft reveal"_q });
	add(u"pg/chats/chat_transitions"_q, u"Пружинная кнопка «Вниз» и переходы чатов"_q, u"Spring scroll-down & chat transitions"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"переходы"_q, u"кнопка вниз"_q, u"анимация"_q, u"transitions"_q });
	add(u"pg/chats/added_stickers"_q, u"Показывать только добавленные стикеры"_q, u"Show only added stickers"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"стикеры"_q, u"добавленные"_q, u"stickers"_q });
	add(u"pg/chats/unlimited_stickers"_q, u"Безлимитные недавние стикеры"_q, u"Unlimited recent stickers"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"недавние стикеры"_q, u"стикеры"_q, u"recent stickers"_q });
	add(u"pg/chats/greeting_sticker"_q, u"Отключить приветственный стикер"_q, u"Disable greeting sticker"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"приветственный стикер"_q, u"стикер"_q, u"greeting"_q });
	add(u"pg/chats/hide_reactions_bar"_q, u"Скрыть панель быстрых реакций"_q, u"Hide quick reactions bar"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"быстрые реакции"_q, u"панель реакций"_q, u"reactions bar"_q });
	add(u"pg/chats/hide_reactions_under"_q, u"Скрыть реакции под сообщениями"_q, u"Hide reactions under messages"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"реакции под сообщениями"_q, u"скрыть реакции"_q, u"reactions"_q });
	add(u"pg/chats/disable_reaction_anim"_q, u"Отключить анимации реакций"_q, u"Disable reaction animations"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"анимации реакций"_q, u"реакции"_q, u"reaction animations"_q });
	add(u"pg/chats/time_seconds"_q, u"Показывать время с секундами"_q, u"Show timestamps with seconds"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"время"_q, u"секунды"_q, u"часы"_q, u"seconds"_q, u"timestamps"_q });
	add(u"pg/chats/hd_photos"_q, u"Всегда отправлять фото в HD"_q, u"Always send photos in HD"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"hd"_q, u"качество фото"_q, u"фото"_q, u"высокое качество"_q, u"photos"_q });
	add(u"pg/chats/online_dialogs"_q, u"Статус «в сети» в списке чатов"_q, u"Show online status in chat list"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"в сети"_q, u"онлайн"_q, u"точка онлайн"_q, u"список чатов"_q, u"online"_q });

	// --- Auto-Reply (Автоответчик) ---
	add(u"pg/autoreply/section"_q, u"Автоответчик"_q, u"Auto-Reply"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"автоответ"_q, u"автоответчик"_q, u"расписание"_q, u"время"_q, u"ключевые слова"_q, u"autoreply"_q, u"auto reply"_q });
	add(u"pg/autoreply/enable"_q, u"Включить автоответчик"_q, u"Enable Auto-Reply"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"автоответ"_q, u"включить"_q, u"enable"_q });
	add(u"pg/autoreply/quote"_q, u"Отвечать цитатой на сообщение"_q, u"Quote triggering message"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"цитата"_q, u"автоответ"_q, u"quote"_q });
	add(u"pg/autoreply/ignore_bots"_q, u"Игнорировать ботов (Автоответчик)"_q, u"Ignore bots (Auto-Reply)"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"боты"_q, u"игнорировать ботов"_q, u"автоответ"_q, u"bots"_q });
	add(u"pg/autoreply/ignore_muted"_q, u"Игнорировать чаты без звука (Автоответчик)"_q, u"Ignore muted chats (Auto-Reply)"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"без звука"_q, u"мьют"_q, u"автоответ"_q, u"muted"_q });
	add(u"pg/autoreply/rules"_q, u"Правила автоответа (время, пользователи, слова)"_q, u"Auto-Reply Rules (schedule, users, keywords)"_q, PixelGramAutoReplyId(), st::menuIconForward,
		{ u"правила"_q, u"по времени"_q, u"по пользователю"_q, u"по содержанию"_q, u"ключевые слова"_q, u"кулдаун"_q, u"rules"_q, u"schedule"_q, u"keywords"_q });

	// --- Plugins (Плагины на ПК) ---
	add(u"pg/plugins/section"_q, u"Плагины (Python)"_q, u"Plugins (Python)"_q, PixelGramPluginsId(), st::menuIconCustomize,
		{ u"плагины"_q, u"плагин"_q, u"python"_q, u"каталог"_q, u"движок"_q, u"plugins"_q, u"plugin"_q, u"extera"_q });

	// --- Link Guard (Защита ссылок) ---
	add(u"pg/linkguard/section"_q, u"Link Guard (Защита ссылок)"_q, u"Link Guard"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"ссылки"_q, u"защита ссылок"_q, u"безопасность"_q, u"антифишинг"_q, u"link guard"_q, u"phishing"_q });
	add(u"pg/linkguard/check"_q, u"Проверять ссылки перед открытием"_q, u"Check links before opening"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"проверка ссылок"_q, u"ссылки"_q, u"link inspection"_q });
	add(u"pg/linkguard/mode"_q, u"Показывать разбор ссылки: Всегда или при подозрении"_q, u"Always show link breakdown (or suspicious only)"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"разбор"_q, u"подозрительные"_q, u"breakdown"_q, u"suspicious"_q });
	add(u"pg/linkguard/expand"_q, u"Разворачивать короткие ссылки"_q, u"Expand shortened URLs"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"короткие ссылки"_q, u"сокращатели"_q, u"bitly"_q, u"expand"_q, u"shortened"_q });
	add(u"pg/linkguard/rdap"_q, u"Узнавать возраст домена (RDAP)"_q, u"Check domain age (RDAP)"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"возраст домена"_q, u"rdap"_q, u"whois"_q, u"домен"_q, u"domain age"_q });
	add(u"pg/linkguard/clean_open"_q, u"Антитрекер: Чистить метки при переходе"_q, u"Anti-Tracker: Strip tracking params on open"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"антитрекер"_q, u"utm"_q, u"метки слежения"_q, u"трекеры"_q, u"tracker"_q, u"clean"_q });
	add(u"pg/linkguard/clean_out"_q, u"Антитрекер: Чистить метки в моих сообщениях"_q, u"Anti-Tracker: Strip trackers in outgoing messages"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"антитрекер"_q, u"исходящие"_q, u"utm"_q, u"outgoing"_q });
	add(u"pg/linkguard/aggressive"_q, u"Агрессивная чистка меток (ref, si, spm, from)"_q, u"Aggressive tracker cleaning (ref, si, spm, from)"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"агрессивная"_q, u"ref"_q, u"si"_q, u"spm"_q, u"антитрекер"_q, u"aggressive"_q });
	add(u"pg/linkguard/db"_q, u"Проверять по базе мошеннических сайтов"_q, u"Check against phishing & scam database"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"фишинг"_q, u"мошенники"_q, u"база"_q, u"скам"_q, u"обновить базу"_q, u"phishing"_q, u"scam"_q, u"database"_q });
	add(u"pg/linkguard/whitelist"_q, u"Доверенные домены (Исключения Link Guard)"_q, u"Trusted Domains (Link Guard Whitelist)"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"исключения"_q, u"доверенные"_q, u"белый список"_q, u"whitelist"_q, u"trusted"_q });
	add(u"pg/linkguard/stats"_q, u"Статистика Link Guard (вырезано меток)"_q, u"Link Guard Statistics"_q, PixelGramLinkGuardId(), st::menuIconManage,
		{ u"статистика"_q, u"сброс статистики"_q, u"stats"_q });

	// --- Proxy & Other (Прокси и прочее) ---
	add(u"pg/other/section"_q, u"Прокси и прочее"_q, u"Proxy & Other"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"прокси"_q, u"прочее"_q, u"другое"_q, u"proxy"_q, u"other"_q });
	add(u"pg/other/local_premium"_q, u"Локальный Telegram Premium"_q, u"Local Telegram Premium"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"премиум"_q, u"локальный премиум"_q, u"premium"_q });
	add(u"pg/other/auto_updates"_q, u"Автопроверка обновлений при запуске"_q, u"Auto-check updates on launch"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"автопроверка"_q, u"обновления"_q, u"updates"_q });
	add(u"pg/other/disable_ads"_q, u"Отключить рекламу и спонсор прокси"_q, u"Disable ads & proxy sponsor"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"реклама"_q, u"спонсор"_q, u"спонсор прокси"_q, u"убрать рекламу"_q, u"ads"_q, u"sponsor"_q });
	add(u"pg/other/blur_media"_q, u"Размытие фона медиавьювера"_q, u"Blur media viewer background"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"размытие"_q, u"блюр"_q, u"медиавьювер"_q, u"просмотрщик"_q, u"blur"_q });
	add(u"pg/other/confirm_stickers"_q, u"Подтверждать отправку стикеров"_q, u"Confirm sending stickers"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"подтверждение"_q, u"подтверждать"_q, u"стикеры"_q, u"confirm"_q, u"stickers"_q });
	add(u"pg/other/confirm_voice"_q, u"Подтверждать отправку голосовых сообщений"_q, u"Confirm sending voice messages"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"подтверждение"_q, u"голосовые"_q, u"гс"_q, u"confirm"_q, u"voice"_q });
	add(u"pg/other/confirm_round"_q, u"Подтверждать отправку видеосообщений (кружков)"_q, u"Confirm sending video messages"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"подтверждение"_q, u"кружки"_q, u"кружок"_q, u"видеосообщения"_q, u"confirm"_q, u"round"_q });
	add(u"pg/other/confirm_calls"_q, u"Подтверждать перед звонком"_q, u"Confirm before calling"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"подтверждение"_q, u"звонок"_q, u"звонки"_q, u"confirm"_q, u"call"_q });
	add(u"pg/other/webview_android"_q, u"Маскировать Webview под Android"_q, u"Spoof Webview as Android"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"webview"_q, u"мини приложения"_q, u"мини-приложения"_q, u"боты"_q, u"android"_q, u"spoof"_q });
	add(u"pg/other/webview_size"_q, u"Увеличенная высота и ширина окна Webview"_q, u"Increased Webview window height & width"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"webview"_q, u"высота"_q, u"ширина"_q, u"размер окна"_q, u"height"_q, u"width"_q });
	add(u"pg/other/ws_proxy"_q, u"Встроенный TG WS-Proxy"_q, u"Built-in TG WS-Proxy"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"прокси"_q, u"ws-proxy"_q, u"websocket"_q, u"впн"_q, u"обход"_q, u"proxy"_q });
	add(u"pg/other/ws_proxy_tls"_q, u"Отключить TLS для встроенных CF-зеркал (WS-Proxy)"_q, u"Disable TLS for built-in CF mirrors (WS-Proxy)"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"tls"_q, u"wss"_q, u"зеркала"_q, u"cloudflare"_q, u"прокси"_q, u"cf"_q });
	add(u"pg/other/ws_proxy_params"_q, u"Настройки WS-Proxy (порт, свой домен, секрет, tg://proxy)"_q, u"WS-Proxy settings (port, custom domain, secret, link)"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"порт"_q, u"домен"_q, u"секрет"_q, u"ссылка прокси"_q, u"применить прокси"_q, u"port"_q, u"domain"_q, u"secret"_q });
	add(u"pg/other/boost_network"_q, u"Ускорение загрузок и сети"_q, u"Boost downloads & network"_q, PixelGramOtherId(), st::menuIconStorage,
		{ u"ускорение"_q, u"загрузка"_q, u"скорость"_q, u"сеть"_q, u"прокси"_q, u"boost"_q, u"download"_q, u"speed"_q });
	add(u"pg/chats/collapse_voice"_q, u"Сворачивать расшифровку ГС по умолчанию"_q, u"Collapse voice transcripts by default"_q, PixelGramChatsId(), st::menuIconChatBubble,
		{ u"расшифровка"_q, u"гс"_q, u"голос"_q, u"сворачивать"_q, u"voice"_q, u"transcript"_q, u"collapse"_q });
	add(u"pg/appearance/header_title"_q, u"Заголовок окна"_q, u"Window header title"_q, PixelGramAppearanceId(), st::menuIconCustomize,
		{ u"заголовок"_q, u"название окна"_q, u"шапка"_q, u"header"_q, u"title"_q });
	add(u"pg/appearance/chat_menu"_q, u"Настройка пунктов меню чата (блокировка и удалённые)"_q, u"Customize chat menu items (lock & deleted)"_q, PixelGramAppearanceId(), st::menuIconCustomize,
		{ u"меню чата"_q, u"три точки"_q, u"удалённые"_q, u"блокировка"_q, u"chat menu"_q });
	add(u"pg/security/chat_lock"_q, u"Блокировка чатов (PIN / пароль)"_q, u"Chat lock (PIN / password)"_q, PixelGramId(), st::menuIconLock,
		{ u"замок"_q, u"блокировка"_q, u"пароль"_q, u"пин"_q, u"pin"_q, u"lock"_q, u"passcode"_q, u"защита"_q });

	return out;
}

void ShowPeerSpyArchive(
		not_null<Window::SessionController*> controller,
		uint64 peerId,
		const QString &peerTitle) {
	gArchivePeerFilterId = peerId;
	gArchivePeerFilterTitle = peerTitle;
	controller->showSettings(PixelGramSpyArchiveId());
}

} // namespace Settings
