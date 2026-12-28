/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "base/weak_ptr.h"
#include "core/version.h"
#include "window/main_window.h"
#include "styles/style_layers.h"
#include "settings/sections/settings_pixelgram.h"
#include "core/pixelgram_link_guard.h"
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
		Painter p(this);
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
		const auto meta = u"в сети • %1 • MD3"_q.arg(M3VariantTitle(cfg.m3ColorSchemeVariant, false));
		p.drawText(QRect(textX, pad + style::ConvertScale(18), width() - textX - pad, style::ConvertScale(16)), Qt::AlignLeft | Qt::AlignVCenter, meta);

		// Incoming bubble
		const auto bH = style::ConvertScale(34);
		const auto bR = bH / 2.;
		auto msgFont = st::normalFont->f;
		msgFont.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto msgFm = QFontMetrics(msgFont);
		p.setFont(msgFont);

		const auto inText = u"Предпросмотр темы"_q;
		const auto inW = std::min(msgFm.horizontalAdvance(inText) + style::ConvertScale(28), width() - 2 * pad - style::ConvertScale(40));
		const auto inRect = QRect(pad, pad + avSize + style::ConvertScale(14), inW, bH);
		p.setPen(Qt::NoPen);
		p.setBrush(roles.surfaceContainerHigh);
		p.drawRoundedRect(inRect, bR, bR);
		p.setPen(roles.onSurface);
		p.drawText(inRect, Qt::AlignCenter, inText);

		// Outgoing bubble
		const auto outText = u"Плавно, ярко, по-твоему ✓✓"_q;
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
		auto p = Painter(this);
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
		box->setTitle(rpl::single(u"Темы"_q));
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
				object_ptr<PgSwatchOptionRow>(box, M3VariantTitle(i, true), dots, i == cur),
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
		box->setTitle(rpl::single(u"Контрастность М3"_q));
		const auto seed = GetM3SeedColor();
		const auto isDark = Window::Theme::IsNightMode();
		const auto variant = CurrentConfig().m3ColorSchemeVariant;
		const auto cur = CurrentConfig().m3ContrastLevel;
		struct Option {
			const char16_t *label;
			double value;
		};
		const Option kOpts[] = {
			{ u"Мягкий (-0.3)", -0.3 },
			{ u"Стандарт (0.0)", 0.0 },
			{ u"Повышенный (+0.5)", 0.5 },
			{ u"Высокий (+1.0)", 1.0 },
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
				object_ptr<PgSwatchOptionRow>(box, QString(opt.label), dots, isSel),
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
	const char16_t *name;
	uint32 argb;
};

constexpr AccentSwatch kAccentSwatches[] = {
	{ u"Лавандовый", 0xFF917BBD },
	{ u"Коралловый", 0xFFE57373 },
	{ u"Океан", 0xFF3B82F6 },
	{ u"Небесный", 0xFF0EA5E9 },
	{ u"Изумрудный", 0xFF10B981 },
	{ u"Лайм", 0xFF65A30D },
	{ u"Янтарный", 0xFFF59E0B },
	{ u"Персиковый", 0xFFF97316 },
	{ u"Розовый", 0xFFEC4899 },
	{ u"Малиновый", 0xFFE11D48 },
	{ u"Индиго", 0xFF6366F1 },
	{ u"Графит", 0xFF64748B },
};

class PgAccentPickerWidget final : public Ui::RpWidget {
public:
	PgAccentPickerWidget(QWidget *parent, uint32 initialArgb)
	: RpWidget(parent)
	, _selected(initialArgb) {
		setMouseTracking(true);
		setCursor(style::cur_pointer);
		resize(style::ConvertScale(340), style::ConvertScale(286));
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
		Painter p(this);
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
			const char16_t *text;
			QColor bg;
			QColor fg;
		} pills[] = {
			{ u"Кнопка", r.primaryContainer, r.onPrimaryContainer },
			{ u"Ссылка", r.surfaceContainerLow, r.primary },
			{ u"Чат ✓✓", Ui::BlendColors(r.surfaceContainerHigh, r.primaryContainer, 0.7), r.onPrimaryContainer },
		};
		for (auto i = 0; i != 3; ++i) {
			const auto pr = QRect(pad + i * (pillW + gap), pad, pillW, pillH);
			p.setPen(Qt::NoPen);
			p.setBrush(pills[i].bg);
			p.drawRoundedRect(pr, pillH / 2., pillH / 2.);
			p.setPen(pills[i].fg);
			p.drawText(pr, Qt::AlignCenter, QString(pills[i].text));
		}

		// 4x3 grid of circular color swatches
		const auto gridTop = pad + pillH + style::ConvertScale(18);
		const auto cellW = width() / 4;
		const auto cellH = style::ConvertScale(72);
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
				QRect(col * cellW, cy + circleSize / 2 + style::ConvertScale(4), cellW, style::ConvertScale(18)),
				Qt::AlignCenter,
				QString(kAccentSwatches[i].name));
		}
	}

	void mousePressEvent(QMouseEvent *e) override {
		const auto pad = style::ConvertScale(8);
		const auto pillH = style::ConvertScale(36);
		const auto gridTop = pad + pillH + style::ConvertScale(18);
		const auto cellW = width() / 4;
		const auto cellH = style::ConvertScale(72);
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
		Painter p(this);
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
		box->setTitle(rpl::single(u"Цвет акцента"_q));
		const auto picker = box->addRow(
			object_ptr<PgAccentPickerWidget>(box, CurrentConfig().m3SeedColor),
			style::margins(8, 0, 8, 4));
		const auto hexBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(u"Своя палитра (HEX)"_q),
			st::settingsButtonNoIcon);
		hexBtn->setClickedCallback([=] {
			controller->show(Box([=](not_null<Ui::GenericBox*> hexBox) {
				hexBox->setTitle(rpl::single(u"Своя палитра (HEX)"_q));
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
				hexBox->addButton(rpl::single(u"Выбрать"_q), [=] {
					const auto c = QColor(input->getLastText().trimmed());
					const auto finalColor = c.isValid() ? c : hsv->color();
					picker->setSelectedColor(finalColor.rgba());
					hexBox->closeBox();
				});
				hexBox->addButton(tr::lng_cancel(), [=] { hexBox->closeBox(); });
			}));
		});
		box->addButton(rpl::single(u"Применить"_q), [=] {
			const auto c = picker->selectedColor();
			box->closeBox();
			onApplied(c);
		});
		box->addButton(tr::lng_cancel(), [=] { box->closeBox(); });
	}));
}

QString AvatarShapeName(AvatarShape s) {
	switch (s) {
	case AvatarShape::Circle: return u"Круг"_q;
	case AvatarShape::Squircle: return u"Сквиркл"_q;
	case AvatarShape::Cookie: return u"Печенье"_q;
	case AvatarShape::Sunflower: return u"Цветок"_q;
	case AvatarShape::Clover: return u"Клевер"_q;
	case AvatarShape::Hexagon: return u"Шестиугольник"_q;
	case AvatarShape::Custom: return u"Свой радиус"_q;
	}
	return u"Круг"_q;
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
			Painter p(this);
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
		box->setTitle(rpl::single(u"Форма аватарок Material 3"_q));
		auto &cfg = CurrentConfig();
		const auto preview = box->addRow(object_ptr<BoxAvatarPreview>(box));
		const auto group = std::make_shared<Ui::RadioenumGroup<AvatarShape>>(cfg.avatarShape);
		const auto addRadio = [&](AvatarShape val, const QString &label) {
			box->addRow(
				object_ptr<Ui::Radioenum<AvatarShape>>(box, group, val, label, st::defaultBoxCheckbox),
				style::margins(16, 3, 16, 3));
		};
		addRadio(AvatarShape::Circle, u"Круг (Circle)"_q);
		addRadio(AvatarShape::Squircle, u"Сквиркл (Squircle)"_q);
		addRadio(AvatarShape::Cookie, u"Печенье (Cookie M3)"_q);
		addRadio(AvatarShape::Sunflower, u"Цветок (Sunflower M3)"_q);
		addRadio(AvatarShape::Clover, u"Клевер (Clover M3)"_q);
		addRadio(AvatarShape::Hexagon, u"Шестиугольник (Hexagon M3)"_q);
		addRadio(AvatarShape::Custom, u"Свой радиус (Кастом)"_q);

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
			object_ptr<Ui::Checkbox>(box, u"Скруглять только один угол"_q, cfg.singleCornerRadius, st::defaultBoxCheckbox),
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

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = Painter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		if (isOver() && isEnabled()) {
			const auto inset = style::ConvertScale(6);
			p.setPen(Qt::NoPen);
			p.setBrush(PgAlpha(roles.onSurface, 18));
			p.drawRoundedRect(
				rect().adjusted(inset, 1, -inset, -1),
				style::ConvertScale(16),
				style::ConvertScale(16));
		}
		auto ripple = PgAlpha(roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);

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
};

class PgCardGroup final : public Ui::VerticalLayout {
public:
	PgCardGroup(QWidget *parent, QString header)
	: VerticalLayout(parent)
	, _header(std::move(header)) {
		if (!_header.isEmpty()) {
			const auto hdr = add(object_ptr<Ui::RpWidget>(this));
			hdr->resize(100, style::ConvertScale(34));
			hdr->paintRequest() | rpl::on_next([=] {
				auto p = Painter(hdr);
				const auto &roles = CurrentM3Roles();
				auto font = st::semiboldFont->f;
				font.setPixelSize(std::max(style::ConvertScale(13), 1));
				p.setFont(font);
				p.setPen(roles.primary);
				const auto left = style::ConvertScale(18);
				p.drawText(QRect(left, style::ConvertScale(8), hdr->width() - 2 * left, hdr->height() - style::ConvertScale(8)), Qt::AlignLeft | Qt::AlignVCenter, _header);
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
		const auto row = add(object_ptr<PgHubRow>(this, icon, std::move(title), std::move(subtitle), std::move(value), lobes));
		row->setClickedCallback(std::move(onClick));
		return row;
	}

	void finish() {
		const auto pad = add(object_ptr<Ui::RpWidget>(this));
		pad->resize(100, style::ConvertScale(8));
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = Painter(this);
		PainterHighQualityEnabler hq(p);
		const auto radius = style::ConvertScale(22);
		p.setPen(QPen(PgCardBorder(), 1.));
		p.setBrush(PgCardBg());
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);
	}

private:
	QString _header;
};

// ------------------ Top Hero Card (Android PixelGram style) ------------------
class PixelGramHeaderWidget : public Ui::RpWidget {
public:
	PixelGramHeaderWidget(QWidget *parent) : RpWidget(parent) {
		resize(parent->width(), style::ConvertScale(124));
	}
protected:
	void paintEvent(QPaintEvent *e) override {
		Painter p(this);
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
		const auto sub = u"Призрак: %1/5  •  Архив удалённых: %2"_q.arg(ghostCount).arg(archiveCount);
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
			cfg.wsProxyEnabled ? u"Прокси Вкл"_q : u"Прокси Выкл"_q,
			cfg.antiDelete ? u"Анти-удал. Вкл"_q : u"Анти-удал. Выкл"_q,
			allMat ? u"Material 3"_q : (allClassic ? u"Classic UI"_q : u"Свой UI"_q),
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
		box->setTitle(rpl::single(u"Конфиги и сброс"_q));
		box->addRow(object_ptr<Ui::FlatLabel>(
			box,
			rpl::single(u"Экспортируйте или импортируйте все настройки PixelGram в формате JSON через буфер обмена."_q),
			st::boxLabel));
		Ui::AddSkip(box->verticalLayout(), 8);

		const auto exportBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(u"Экспортировать конфиг в буфер обмена"_q),
			st::settingsButton,
			{ &st::menuIconCopy });
		exportBtn->setClickedCallback([=] {
			const auto json = ExportConfigJson();
			if (auto cb = QGuiApplication::clipboard()) {
				cb->setText(json);
			}
			controller->showToast(u"Конфиг PixelGram скопирован в буфер"_q);
		});

		const auto importBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(u"Импортировать конфиг из буфера обмена"_q),
			st::settingsButton,
			{ &st::menuIconRestore });
		importBtn->setClickedCallback([=] {
			const auto cb = QGuiApplication::clipboard();
			const auto json = cb ? cb->text() : QString();
			const auto applyImport = [=] {
				if (ImportConfigJson(json)) {
					ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
					controller->showToast(u"Конфиг успешно импортирован"_q);
					box->closeBox();
				} else {
					controller->showToast(u"Некорректный или слишком большой JSON-конфиг"_q);
				}
			};
			const auto secChanges = DetectSecuritySensitiveConfigChanges(json);
			if (!secChanges.isEmpty()) {
				const auto msg = u"Импортируемый конфиг изменяет параметры безопасности:\n• "_q
					+ secChanges.join(u"\n• "_q)
					+ u"\n\nПродолжить импорт?"_q;
				controller->show(Ui::MakeConfirmBox({
					.text = rpl::single(msg),
					.confirmed = [=](Fn<void()> close) {
						close();
						applyImport();
					},
					.confirmText = rpl::single(u"Импортировать"_q),
				}));
				return;
			}
			applyImport();
		});

		const auto resetBtn = AddButtonWithIcon(
			box->verticalLayout(),
			rpl::single(u"Сбросить настройки по умолчанию"_q),
			st::settingsAttentionButtonWithIcon,
			{ &st::menuIconDelete });
		resetBtn->setClickedCallback([=] {
			controller->show(Ui::MakeConfirmBox({
				.text = rpl::single(u"Сбросить все настройки PixelGram к значениям по умолчанию?"_q),
				.confirmed = [=](Fn<void()> close) {
					ResetConfigToDefaults();
					ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
					controller->showToast(u"Настройки сброшены"_q);
					close();
					box->closeBox();
				},
				.confirmText = rpl::single(u"Сбросить"_q),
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
		auto p = Painter(this);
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
		auto p = Painter(this);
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
			return rpl::single(u"Удалёнки • "_q + _peerFilterTitle);
		}
		return rpl::single(u"Архив удалённых (%1)"_q.arg(GetSpyArchiveCount()));
	}

private:
	const uint64 _peerFilterId = 0;
	const QString _peerFilterTitle;

	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		const auto isMaterial = !CurrentConfig().classicTelegramSettings;
		if (isMaterial) {
			content->paintRequest() | rpl::on_next([=] {
				auto p = Painter(content);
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
				rpl::single(u"Поиск по тексту или чату…"_q)),
			style::margins(style::ConvertScale(16), style::ConvertScale(8), style::ConvertScale(16), style::ConvertScale(6)));

		// Filter pills row: Все / Удалённые / Изменённые / TTL
		const auto filterIndex = std::make_shared<int>(0);
		const auto filterBar = content->add(
			object_ptr<Ui::RpWidget>(content),
			style::margins(style::ConvertScale(12), style::ConvertScale(2), style::ConvertScale(12), style::ConvertScale(6)));
		filterBar->resize(100, style::ConvertScale(36));
		const QString chipLabels[] = {
			u"Все"_q,
			u"Удалённые"_q,
			u"Изменённые"_q,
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

				const auto text = e.text.isEmpty() ? u"[Пусто]"_q : e.text;
				const auto peer = e.peerTitle.isEmpty() ? u"Чат"_q : e.peerTitle;
				if (!q.isEmpty()
					&& !text.toLower().contains(q)
					&& !peer.toLower().contains(q)
					&& !e.senderName.toLower().contains(q)) {
					continue;
				}
				const auto dt = QDateTime::fromSecsSinceEpoch(e.deletedAt).toString(u"dd.MM HH:mm"_q);
				const auto kindTag = (e.kind == SpyEntryKind::Edited)
					? u"изменено"_q
					: (e.kind == SpyEntryKind::Ttl)
					? u"TTL"_q
					: u"удалено"_q;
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
						(*menuHolder)->addAction(u"Показать в чате"_q, [=] {
							controller()->showPeerHistory(
								PeerId(entryCopy.peerId),
								{},
								MsgId(entryCopy.msgId));
						}, &st::menuIconShowInChat);
					}
					(*menuHolder)->addAction(u"Переслать"_q, [=] {
						FastShareLink(controller(), text);
					}, &st::menuIconForward);
					(*menuHolder)->addAction(u"Копировать текст"_q, [=] {
						if (auto cb = QGuiApplication::clipboard()) {
							cb->setText(text);
						}
						controller()->showToast(u"Текст скопирован"_q);
					}, &st::menuIconCopy);
					(*menuHolder)->addAction(u"Сведения"_q, [=] {
						controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
							box->setTitle(rpl::single(u"Сведения о сообщении"_q));
							const auto info = u"Чат: %1\nPeer ID: %2\nMsg ID: %3\nОтправитель: %4\nТип: %5\nВремя: %6\n\n%7"_q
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
					(*menuHolder)->addAction(u"Удалить из базы"_q, [=] {
						RemoveSpyArchiveEntry(entryCopy.peerId, entryCopy.msgId, entryCopy.deletedAt);
						controller()->showToast(u"Запись удалена из архива"_q);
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
							? u"Архив пока пуст. Включите «Анти-удаление сообщений»."_q
							: u"Ничего не найдено по выбранному фильтру."_q),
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
		Painter p(this);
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
		Painter p(this);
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
				auto p = Painter(content);
				p.fillRect(content->rect(), PgPageBg());
			}, content->lifetime());
		}

		const auto margin = style::margins(
			style::ConvertScale(12),
			style::ConvertScale(6),
			style::ConvertScale(12),
			style::ConvertScale(6));

		content->add(object_ptr<PixelGramHeaderWidget>(content), margin);

		const auto &cfg = CurrentConfig();

		// Core Categories (matching Android PixelGramSettingsActivity)
		const auto coreGroup = content->add(
			object_ptr<PgCardGroup>(content, u"Основные категории"_q),
			margin);

		coreGroup->addRow(
			st::menuIconPalette,
			u"Кастом (Темы и вид)"_q,
			u"Палитра Material You, формы аватаров, вид настроек"_q,
			M3VariantTitle(cfg.m3ColorSchemeVariant, true),
			[=] { controller()->showSettings(PixelGramAppearanceId()); },
			12);

		const auto ghostCount = cfg.activeGhostCount();
		coreGroup->addRow(
			st::menuIconStealth,
			u"Призрак (Ghost Mode)"_q,
			u"Скрытие чтения, историй, онлайна и набора текста"_q,
			ghostCount > 0 ? u"Вкл (%1/5)"_q.arg(ghostCount) : u"Выкл"_q,
			[=] { controller()->showSettings(PixelGramGhostId()); },
			4);

		const auto spyCount = GetSpyArchiveCount();
		coreGroup->addRow(
			st::menuIconLock,
			u"Шпион (Spy Mode)"_q,
			u"Анти-удаление, архив удалённых и приватность"_q,
			u"%1 в архиве"_q.arg(spyCount),
			[=] { controller()->showSettings(PixelGramSpyId()); },
			12);

		coreGroup->addRow(
			st::menuIconChatBubble,
			u"Чаты и сообщения"_q,
			u"Пузыри, контекстное меню, стикеры и анимации"_q,
			QString(),
			[=] { controller()->showSettings(PixelGramChatsId()); },
			12);

		coreGroup->finish();

		// Tools & Security
		const auto toolsGroup = content->add(
			object_ptr<PgCardGroup>(content, u"Инструменты и защита"_q),
			margin);

		toolsGroup->addRow(
			st::menuIconManage,
			u"Link Guard (Защита ссылок)"_q,
			u"Проверка ссылок, антитрекер и база фишинга"_q,
			cfg.linkGuardCheckEnabled ? u"ON"_q : u"OFF"_q,
			[=] { controller()->showSettings(PixelGramLinkGuardId()); },
			4);

		toolsGroup->addRow(
			st::menuIconStorage,
			u"Прокси и прочее"_q,
			u"WS-Proxy, локальный Premium, подтверждения, Webview"_q,
			cfg.wsProxyEnabled ? u"Прокси Вкл"_q : u"Прокси Выкл"_q,
			[=] { controller()->showSettings(PixelGramOtherId()); },
			12);

		toolsGroup->addRow(
			st::menuIconTune,
			u"Конфиги и сброс"_q,
			u"Экспорт и импорт настроек PixelGram в JSON"_q,
			u"JSON"_q,
			[=] { ShowConfigsBox(controller()); },
			12);

		const auto availUpdate = PixelGram::AvailableUpdate();
		toolsGroup->addRow(
			st::menuIconRestore,
			u"Обновления PixelGram"_q,
			availUpdate
				? u"Доступна новая версия %1 — нажмите для установки"_q.arg(availUpdate->version)
				: u"Текущая версия %1 • Проверка с GitHub Releases"_q.arg(PixelGram::CurrentDesktopVersion()),
			availUpdate
				? u"v%1"_q.arg(availUpdate->version)
				: u"v%1"_q.arg(PixelGram::CurrentDesktopVersion()),
			[=] { PixelGram::CheckForUpdatesInteractive(controller(), true); },
			4);

		toolsGroup->finish();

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
		return rpl::single(u"Невидимка"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(u"Быстрое управление"_q));
		const auto syncing = std::make_shared<bool>(false);
		const auto masterSetter = std::make_shared<Fn<void(bool)>>();
		const auto childSetters = std::make_shared<std::vector<Fn<void(bool)>>>();
		AddToggle(content, rpl::single(u"Включить режим призрака (всё сразу)"_q), cfg.activeGhostCount() > 0, [=](bool val) {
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

		Ui::AddSubsectionTitle(content, rpl::single(u"Режим инкогнито"_q));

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

		addGhostToggle(u"Не передавать статус «В сети»"_q, cfg.dontSendOnline, [](bool val) {
			CurrentConfig().dontSendOnline = val;
		});

		addGhostToggle(u"Скрывать статус набора текста"_q, cfg.dontSendTyping, [](bool val) {
			CurrentConfig().dontSendTyping = val;
			CurrentConfig().hideTyping = val;
		});

		addGhostToggle(u"Не отмечать сообщения прочитанными"_q, cfg.dontReadMessages, [](bool val) {
			CurrentConfig().dontReadMessages = val;
		});

		addGhostToggle(u"Не отмечать истории просмотренными"_q, cfg.dontReadStories, [](bool val) {
			CurrentConfig().dontReadStories = val;
		});

		AddToggle(content, rpl::single(u"Отмечать прочитанным при отправке сообщения"_q), cfg.markReadAfterAction, [](bool val) {
			CurrentConfig().markReadAfterAction = val;
			SaveConfig();
		});

		addGhostToggle(u"Автоматически переходить в офлайн"_q, cfg.goOfflineAutomatically, [](bool val) {
			CurrentConfig().goOfflineAutomatically = val;
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Истории"_q));
		AddToggle(content, rpl::single(u"Предупреждать перед открытием историй"_q), cfg.storyGhostAlert, [](bool val) {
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
		return rpl::single(u"Шпион"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(u"Сообщения и приватность"_q));

		AddToggle(content, rpl::single(u"Анти-удаление сообщений"_q), cfg.antiDelete, [](bool val) {
			CurrentConfig().antiDelete = val;
			SaveConfig();
		});

		const auto markText = [](const Config &c) {
			switch (c.antiDeleteMark) {
			case AntiDeleteMark::Text: return u"Текст «Удалено»"_q;
			case AntiDeleteMark::Emoji: return u"Эмодзи «🗑️»"_q;
			case AntiDeleteMark::Hidden: return u"Скрыть метку"_q;
			case AntiDeleteMark::Custom: return u"Своя: "_q + c.antiDeleteCustomMark;
			}
			return u"Текст «Удалено»"_q;
		};
		const auto markVal = std::make_shared<rpl::variable<QString>>(markText(cfg));
		const auto markBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Метка удалённых сообщений"_q),
			markVal->value(),
			st::settingsButtonNoIcon);
		markBtn->setClickedCallback([=] {
			const auto cur = static_cast<int>(CurrentConfig().antiDeleteMark);
			ShowChoiceBox(
				controller(),
				u"Метка удалённых сообщений"_q,
				{
					u"Текст «Удалено»"_q,
					u"Эмодзи «🗑️»"_q,
					u"Скрыть метку"_q,
					u"Свой текст или эмодзи…"_q,
				},
				cur,
				[=](int idx) {
					if (idx == 3) {
						controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
							box->setTitle(rpl::single(u"Своя метка (текст или эмодзи)"_q));
							const auto input = box->addRow(object_ptr<Ui::InputField>(
								box,
								st::defaultInputField,
								rpl::single(u"Например: удалено"_q),
								CurrentConfig().antiDeleteCustomMark));
							box->addButton(rpl::single(u"Сохранить"_q), [=] {
								const auto t = input->getLastText().trimmed();
								CurrentConfig().antiDeleteCustomMark = t.isEmpty() ? u"удалено"_q : t;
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
			const char16_t *name;
			uint32 value;
		} kMarkColors[] = {
			{ u"По умолчанию", 0 },
			{ u"Красный", 0xFFFF5252 },
			{ u"Оранжевый", 0xFFFF9800 },
			{ u"Зелёный", 0xFF4CAF50 },
			{ u"Синий", 0xFF448AFF },
			{ u"Фиолетовый", 0xFFAB47BC },
			{ u"Розовый", 0xFFEC407A },
		};
		const auto colorName = [](uint32 val) {
			for (const auto &opt : kMarkColors) {
				if (opt.value == val) return QString(opt.name);
			}
			return u"По умолчанию"_q;
		};
		const auto colorVal = std::make_shared<rpl::variable<QString>>(colorName(cfg.antiDeleteMarkColor));
		const auto colorBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Цвет метки удалённых"_q),
			colorVal->value(),
			st::settingsButtonNoIcon);
		colorBtn->setClickedCallback([=] {
			auto cur = 0;
			std::vector<QString> names;
			for (auto i = 0; i != int(std::size(kMarkColors)); ++i) {
				names.push_back(QString(kMarkColors[i].name));
				if (kMarkColors[i].value == CurrentConfig().antiDeleteMarkColor) {
					cur = i;
				}
			}
			ShowChoiceBox(
				controller(),
				u"Цвет метки удалённых"_q,
				std::move(names),
				cur,
				[=](int idx) {
					CurrentConfig().antiDeleteMarkColor = kMarkColors[idx].value;
					SaveConfig();
					*colorVal = QString(kMarkColors[idx].name);
					controller()->session().data().requestAllViewsResize();
					for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
				});
		});

		AddToggle(content, rpl::single(u"Полупрозрачность удалённых сообщений"_q), cfg.translucentDeletedMessages, [=](bool val) {
			CurrentConfig().translucentDeletedMessages = val;
			SaveConfig();
			controller()->session().data().requestAllViewsResize();
			for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
		});

		AddToggle(content, rpl::single(u"Сохранять историю изменений (редакции)"_q), cfg.saveMessageRevisions, [](bool val) {
			CurrentConfig().saveMessageRevisions = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Обход запрета копирования и пересылки"_q), cfg.bypassProtection, [](bool val) {
			CurrentConfig().bypassProtection = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отображать Peer ID в профиле"_q), cfg.showPeerId, [](bool val) {
			CurrentConfig().showPeerId = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Архив удалённых сообщений"_q));

		const auto archiveCountVar = std::make_shared<rpl::variable<QString>>(
			u"%1 сообщ."_q.arg(GetSpyArchiveCount()));
		const auto openArchiveBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Открыть архив удалённых"_q),
			archiveCountVar->value(),
			st::settingsButton,
			{ &st::menuIconLock });
		openArchiveBtn->setClickedCallback([=] {
			ShowSpyArchiveBox(controller());
		});

		const auto cleanText = [](int days) {
			return (days <= 0) ? u"Выкл"_q : u"%1 дн."_q.arg(days);
		};
		const auto cleanVal = std::make_shared<rpl::variable<QString>>(cleanText(cfg.spyAutoCleanDays));
		const auto cleanBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Автоочистка архива"_q),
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
				u"Автоочистка архива"_q,
				{
					u"Выкл (хранить всё)"_q,
					u"Старше 7 дней"_q,
					u"Старше 30 дней"_q,
					u"Старше 90 дней"_q,
				},
				cur,
				[=](int idx) {
					const auto next = presets[idx];
					CurrentConfig().spyAutoCleanDays = next;
					SaveConfig();
					PruneSpyArchive();
					*cleanVal = cleanText(next);
					*archiveCountVar = u"%1 сообщ."_q.arg(GetSpyArchiveCount());
				});
		});

		const auto exportBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Экспортировать архив в JSON (буфер)"_q),
			st::settingsButton,
			{ &st::menuIconCopy });
		exportBtn->setClickedCallback([=] {
			const auto json = ExportSpyArchiveJson();
			if (auto cb = QGuiApplication::clipboard()) {
				cb->setText(json);
			}
			controller()->showToast(u"Архив Шпиона скопирован в буфер обмена"_q);
		});

		const auto importBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Импортировать архив из JSON (буфер)"_q),
			st::settingsButton,
			{ &st::menuIconRestore });
		importBtn->setClickedCallback([=] {
			const auto cb = QGuiApplication::clipboard();
			const auto added = ImportSpyArchiveJson(cb ? cb->text() : QString());
			if (added >= 0) {
				*archiveCountVar = u"%1 сообщ."_q.arg(GetSpyArchiveCount());
				controller()->showToast(u"Импортировано записей: %1"_q.arg(added));
			} else {
				controller()->showToast(u"В буфере нет корректного JSON архива"_q);
			}
		});

		const auto clearBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Очистить архив удалённых"_q),
			st::settingsAttentionButtonWithIcon,
			{ &st::menuIconDelete });
		clearBtn->setClickedCallback([=] {
			controller()->show(Ui::MakeConfirmBox({
				.text = rpl::single(u"Удалить все сохранённые записи из архива удалённых сообщений?"_q),
				.confirmed = [=](Fn<void()> close) {
					ClearSpyArchive();
					*archiveCountVar = u"0 сообщ."_q;
					controller()->showToast(u"Архив Шпиона очищен"_q);
					close();
				},
				.confirmText = rpl::single(u"Очистить"_q),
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
		return rpl::single(u"Внешний вид"_q);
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
		Ui::AddSubsectionTitle(content, rpl::single(u"Темы и внешний вид"_q));

		// Единый переключатель «Дизайн интерфейса» + разворачиваемая настройка компонентов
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
				return u"Обычный (Telegram)"_q;
			}
			return u"Свой"_q;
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
			rpl::single(u"Дизайн интерфейса"_q),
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
				u"Дизайн интерфейса"_q,
				{
					u"Обычный дизайн (Telegram)"_q,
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
			u"Развернуть ▾"_q);
		const auto expandBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Настроить компоненты отдельно"_q),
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
			*expandLabel = next ? u"Свернуть ▴"_q : u"Развернуть ▾"_q;
		});

		const auto compList = componentsWrap->entity();
		AddToggle(
			compList,
			rpl::single(u"Настройки (карточки Material)"_q),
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
			rpl::single(u"Список чатов (карточки Material)"_q),
			cfg.materialChatList,
			[=](bool v) {
				CurrentConfig().materialChatList = v;
				applyDesignNow(false);
			},
			setChatListToggle.get());
		AddToggle(
			compList,
			rpl::single(u"Чаты и поле ввода (Material)"_q),
			cfg.materialChats,
			[=](bool v) {
				CurrentConfig().materialChats = v;
				applyDesignNow(false);
			},
			setChatsToggle.get());
		AddToggle(
			compList,
			rpl::single(u"Профиль и боковые панели (Material)"_q),
			cfg.materialProfile,
			[=](bool v) {
				CurrentConfig().materialProfile = v;
				applyDesignNow(false);
			},
			setProfileToggle.get());
		AddToggle(
			compList,
			rpl::single(u"Папки и боковая панель (Material)"_q),
			cfg.materialSidebar,
			[=](bool v) {
				CurrentConfig().materialSidebar = v;
				applyDesignNow(false);
			},
			setSidebarToggle.get());
		AddToggle(
			compList,
			rpl::single(u"QR-код (Material Expressive)"_q),
			cfg.materialQrCode,
			[=](bool v) {
				CurrentConfig().materialQrCode = v;
				applyDesignNow(false);
			},
			setQrToggle.get());
		AddToggle(
			compList,
			rpl::single(u"Палитра Material You"_q),
			cfg.materialPalette,
			[=](bool v) {
				CurrentConfig().materialPalette = v;
				applyDesignNow(false);
			},
			setPaletteToggle.get());

		// Темы (стиль схемы с 4-цветным превью)
		const auto variantVal = std::make_shared<rpl::variable<QString>>(
			M3VariantTitle(cfg.m3ColorSchemeVariant, true));
		const auto variantBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Темы"_q),
			variantVal->value(),
			st::settingsButtonNoIcon);
		variantBtn->setClickedCallback([=] {
			ShowThemeVariantBox(controller(), [=](int idx) {
				auto &c = CurrentConfig();
				c.m3ColorSchemeVariant = idx;
				SaveConfig();
				*variantVal = M3VariantTitle(idx, true);
				ApplyM3Scheme(GetM3SeedColor(), Window::Theme::IsNightMode());
				preview->update();
			});
		});

		// Контрастность М3 (с 4-цветным превью)
		const auto contrastVal = std::make_shared<rpl::variable<QString>>(
			QString::number(cfg.m3ContrastLevel, 'f', 1));
		const auto contrastBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Контрастность М3"_q),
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

		// Акцент (12 кружков + 3 живые пилюли + HEX)
		const auto hexLabel = [](uint32 argb) {
			return QString::fromLatin1("#%1")
				.arg(argb & 0xFFFFFF, 6, 16, QLatin1Char('0'))
				.toUpper();
		};
		const auto seedVal = std::make_shared<rpl::variable<QString>>(hexLabel(cfg.m3SeedColor));
		const auto seedBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Акцент"_q),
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

		// Форма аватарок (компактный пункт с модальным превью)
		const auto shapeVal = std::make_shared<rpl::variable<QString>>(AvatarShapeName(cfg.avatarShape));
		const auto shapeBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Форма аватарок"_q),
			shapeVal->value(),
			st::settingsButtonNoIcon);
		shapeBtn->setClickedCallback([=] {
			ShowAvatarShapeBox(controller(), [=] {
				*shapeVal = AvatarShapeName(CurrentConfig().avatarShape);
				preview->update();
			});
		});

		// Фон чата (как на Android: 9 вариантов)
		const auto repaintAllWidgets = [] {
			for (const auto w : QApplication::allWidgets()) {
				w->update();
			}
		};
		const auto chatBgVal = std::make_shared<rpl::variable<QString>>(
			PixelGram::ChatBgModeTitle(cfg.chatBgMode));
		const auto chatBgBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Фон чата"_q),
			chatBgVal->value(),
			st::settingsButtonNoIcon);
		chatBgBtn->setClickedCallback([=] {
			const auto cur = std::clamp(CurrentConfig().chatBgMode, 0, 8);
			ShowChoiceBox(
				controller(),
				u"Фон чата"_q,
				{
					u"Стандартный (тема)"_q,
					u"Сетка"_q,
					u"Градиент темы"_q,
					u"Однотонный"_q,
					u"Узор: точки"_q,
					u"Узор: диагональ"_q,
					u"Узор: волны"_q,
					u"Узор: круги"_q,
					u"Своя картинка"_q,
				},
				cur,
				[=](int idx) {
					if (idx == 8) {
						const auto picked = QFileDialog::getOpenFileName(
							window(),
							u"Выберите картинку для фона чата"_q,
							QString(),
							u"Изображения (*.png *.jpg *.jpeg *.webp *.bmp)"_q);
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

		AddToggle(content, rpl::single(u"Снежинки на фоне чата"_q), cfg.snowInChat, [=](bool val) {
			CurrentConfig().snowInChat = val;
			SaveConfig();
			preview->update();
			repaintAllWidgets();
		});

		AddToggle(content, rpl::single(u"Снежинки в списке чатов"_q), cfg.snowInDialogs, [=](bool val) {
			CurrentConfig().snowInDialogs = val;
			SaveConfig();
			repaintAllWidgets();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Интерфейс"_q));
		AddToggle(content, rpl::single(u"Отключить кастомные фоны чатов"_q), cfg.disableCustomBackgrounds, [](bool val) {
			CurrentConfig().disableCustomBackgrounds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Скрывать эмодзи-статусы пользователей"_q), cfg.hidePremiumStatuses, [](bool val) {
			CurrentConfig().hidePremiumStatuses = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Моноширинный шрифт сообщений"_q), !cfg.monospaceFont.isEmpty(), [](bool val) {
			CurrentConfig().monospaceFont = val ? u"Roboto Mono"_q : QString();
			style::SetCustomMonospaceFont(CurrentConfig().monospaceFont);
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Папки и системный трей"_q));
		AddToggle(content, rpl::single(u"Скрыть вкладку «Все чаты»"_q), cfg.hideAllChatsTab, [=](bool val) {
			CurrentConfig().hideAllChatsTab = val;
			SaveConfig();
			controller()->session().data().chatsFilters().notifyChanged();
		});

		AddToggle(content, rpl::single(u"Монохромная иконка в трее"_q), cfg.trayGhostMode, [](bool val) {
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
		return rpl::single(u"Чаты"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(u"Пузыри сообщений Material 3"_q));

		const auto bubblePreview = content->add(object_ptr<LiveBubblePreview>(content));
		Ui::AddSkip(content, 6);

		content->add(object_ptr<Ui::FlatLabel>(
			content,
			rpl::single(u"Радиус скругления пузырей (px)"_q),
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

		AddToggle(content, rpl::single(u"Отключить хвостик у сообщений"_q), cfg.removeMessageTail, [=](bool val) {
			CurrentConfig().removeMessageTail = val;
			SaveConfig();
			bubblePreview->update();
		});

		AddToggle(content, rpl::single(u"Полупрозрачность удалённых сообщений"_q), cfg.translucentDeletedMessages, [](bool val) {
			CurrentConfig().translucentDeletedMessages = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Скрыть стрелку пересылки рядом с сообщением"_q), cfg.hideSideShareButton, [](bool val) {
			CurrentConfig().hideSideShareButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отключить цветные цитаты и ответы"_q), cfg.disableColorfulReplies, [](bool val) {
			CurrentConfig().disableColorfulReplies = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Автораскрытие скрытых сообщений"_q), cfg.autoRevealSpoilers, [=](bool val) {
			CurrentConfig().autoRevealSpoilers = val;
			SaveConfig();
			controller()->session().data().requestAllViewsResize();
			for (const auto w : QApplication::topLevelWidgets()) { if (w) w->update(); }
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Контекстное меню сообщений"_q));

		const auto addMenuCycle = [&](const QString &title, ContextMenuDisplay &valRef) {
			const auto cycleVal = [=](ContextMenuDisplay curr) {
				return (curr == ContextMenuDisplay::Shown)
					? ContextMenuDisplay::Extended
					: (curr == ContextMenuDisplay::Extended)
					? ContextMenuDisplay::Hidden
					: ContextMenuDisplay::Shown;
			};
			const auto textForVal = [](ContextMenuDisplay v) {
				return (v == ContextMenuDisplay::Shown)
					? u"Всегда"_q
					: (v == ContextMenuDisplay::Extended)
					? u"Shift + Ctrl"_q
					: u"Скрыто"_q;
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
						u"Всегда"_q,
						u"Shift + Ctrl"_q,
						u"Скрыто"_q,
					},
					static_cast<int>(valRef),
					[=, &valRef](int idx) {
						valRef = static_cast<ContextMenuDisplay>(idx);
						SaveConfig();
						*labelValue = textForVal(valRef);
					});
			});
		};

		addMenuCycle(u"Снимок сообщения"_q, cfg.menuMessageShot);
		addMenuCycle(u"Список реакций"_q, cfg.menuReactions);
		addMenuCycle(u"Просмотры сообщения"_q, cfg.menuViews);
		addMenuCycle(u"Скрыть локально"_q, cfg.menuHideLocally);
		addMenuCycle(u"Сообщения автора"_q, cfg.menuUserMessages);

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Строка ввода сообщения"_q));

		AddToggle(content, rpl::single(u"Отображать кнопку подарка"_q), cfg.showGiftButton, [](bool val) {
			CurrentConfig().showGiftButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отображать кнопку записи голоса"_q), cfg.showVoiceButton, [](bool val) {
			CurrentConfig().showVoiceButton = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Звуки интерфейса (UI Sound Effects)"_q), cfg.uiSounds, [](bool val) {
			CurrentConfig().uiSounds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Анимация морфинга кнопки записи (Material 3)"_q), cfg.dynamicVoiceMorph, [](bool val) {
			CurrentConfig().dynamicVoiceMorph = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Анимация набора и стирания текста (Fluid Typing & Erase)"_q), cfg.typingAnimation, [](bool val) {
			CurrentConfig().typingAnimation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Анимированные касания (AnimTou - Fluid Touch Ripples)"_q), cfg.animTouRipples, [](bool val) {
			CurrentConfig().animTouRipples = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Стикеры и реакции"_q));

		AddToggle(content, rpl::single(u"Показывать только добавленные стикеры"_q), cfg.showOnlyAddedStickers, [](bool val) {
			CurrentConfig().showOnlyAddedStickers = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Безлимитные недавние стикеры"_q), cfg.unlimitedRecentStickers, [](bool val) {
			CurrentConfig().unlimitedRecentStickers = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отключить приветственный стикер"_q), cfg.disableGreetingSticker, [](bool val) {
			CurrentConfig().disableGreetingSticker = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Скрыть панель быстрых реакций"_q), cfg.hideReactionsBar, [](bool val) {
			CurrentConfig().hideReactionsBar = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Скрыть реакции под сообщениями"_q), cfg.hideReactionsUnderMessage, [](bool val) {
			CurrentConfig().hideReactionsUnderMessage = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отключить анимации реакций"_q), cfg.hideReactionsAnimations, [](bool val) {
			CurrentConfig().hideReactionsAnimations = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 8);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Дополнительно"_q));

		AddToggle(content, rpl::single(u"Показывать время с секундами"_q), cfg.timeWithSeconds, [](bool val) {
			CurrentConfig().timeWithSeconds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Всегда отправлять фото в HD"_q), cfg.alwaysSendHdPhotos, [](bool val) {
			CurrentConfig().alwaysSendHdPhotos = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Статус «в сети» в списке чатов"_q), cfg.showOnlineStatusInDialogs, [](bool val) {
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
		return rpl::single(u"Другое"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		Ui::AddSubsectionTitle(content, rpl::single(u"Расширенные функции"_q));

		AddToggle(content, rpl::single(u"Локальный Telegram Premium"_q), cfg.localPremium, [](bool val) {
			CurrentConfig().localPremium = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Автопроверка обновлений при запуске"_q), cfg.autoCheckUpdates, [](bool val) {
			CurrentConfig().autoCheckUpdates = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отключить рекламу (Disable Ads)"_q), cfg.disableAds, [](bool val) {
			CurrentConfig().disableAds = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Размытие фона медиавьювера"_q), cfg.blurMediaBackground, [](bool val) {
			CurrentConfig().blurMediaBackground = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Отображать Peer ID в профиле"_q), cfg.showPeerId, [](bool val) {
			CurrentConfig().showPeerId = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Подтверждение отправки"_q));

		AddToggle(content, rpl::single(u"Подтверждать отправку стикеров"_q), cfg.stickerConfirmation, [](bool val) {
			CurrentConfig().stickerConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Подтверждать отправку голосовых сообщений"_q), cfg.voiceConfirmation, [](bool val) {
			CurrentConfig().voiceConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Подтверждать отправку видеосообщений (кружков)"_q), cfg.roundConfirmation, [](bool val) {
			CurrentConfig().roundConfirmation = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Подтверждать перед звонком"_q), cfg.confirmCalls, [](bool val) {
			CurrentConfig().confirmCalls = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Мини-приложения (Webview)"_q));

		AddToggle(content, rpl::single(u"Маскировать Webview под Android"_q), cfg.spoofWebviewAsAndroid, [](bool val) {
			CurrentConfig().spoofWebviewAsAndroid = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Увеличенная высота окна Webview"_q), cfg.increaseWebviewHeight, [](bool val) {
			CurrentConfig().increaseWebviewHeight = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Увеличенная ширина окна Webview"_q), cfg.increaseWebviewWidth, [](bool val) {
			CurrentConfig().increaseWebviewWidth = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		Ui::AddSubsectionTitle(content, rpl::single(u"Локальный прокси (WS-Proxy)"_q));

		AddToggle(content, rpl::single(u"Встроенный TG WS-Proxy"_q), cfg.wsProxyEnabled, [](bool val) {
			CurrentConfig().wsProxyEnabled = val;
			SaveConfig();
			if (val) {
				PixelGram::WsProxy::Start();
			} else {
				PixelGram::WsProxy::Stop();
			}
		});

		AddToggle(content, rpl::single(u"Отключить TLS для встроенных CF-зеркал"_q), cfg.wsProxyDisableTls, [](bool val) {
			CurrentConfig().wsProxyDisableTls = val;
			SaveConfig();
			if (CurrentConfig().wsProxyEnabled) {
				PixelGram::WsProxy::Restart();
			}
		});

		AddButtonWithLabel(
			content,
			rpl::single(u"Статус"_q),
			PixelGram::WsProxy::StatusValue(),
			st::settingsButtonNoIcon,
			{});

		AddButtonWithLabel(
			content,
			rpl::single(u"Тип прокси"_q),
			rpl::single(u"MTProto"_q),
			st::settingsButtonNoIcon,
			{});

		auto portValue = content->lifetime().make_state<rpl::variable<QString>>(
			QString::number(cfg.wsProxyPort));

		const auto portBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Адрес и порт"_q),
			portValue->value() | rpl::map([](const QString &p) { return u"127.0.0.1:"_q + p; }),
			st::settingsButtonNoIcon,
			{});

		portBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(u"Порт локального прокси"_q));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(u"Порт (1-65535)"_q),
					QString::number(CurrentConfig().wsProxyPort)));
				box->addButton(rpl::single(u"Сохранить"_q), [=] {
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
						controller()->showToast(u"Порт изменён на %1"_q.arg(port));
					}
					box->closeBox();
				});
				box->addButton(rpl::single(u"Отмена"_q), [=] { box->closeBox(); });
			}));
		});

		const auto customDomainVar = content->lifetime().make_state<rpl::variable<QString>>(
			cfg.wsProxyCustomDomain.isEmpty() ? u"По умолчанию"_q : cfg.wsProxyCustomDomain);
		const auto customDomainBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Свой домен прокси (всегда WSS)"_q),
			customDomainVar->value(),
			st::settingsButtonNoIcon,
			{});
		customDomainBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(u"Свой домен WS-Proxy"_q));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(u"proxy.example.com (пусто — по умолчанию)"_q),
					CurrentConfig().wsProxyCustomDomain));
				box->addButton(rpl::single(u"Сохранить"_q), [=] {
					const auto dom = input->getLastText().trimmed().toLower();
					if (!IsValidWsProxyCustomDomain(dom)) {
						controller()->showToast(u"Некорректный домен (локальные адреса и IP запрещены)"_q);
						return;
					}
					CurrentConfig().wsProxyCustomDomain = dom;
					SaveConfig();
					*customDomainVar = dom.isEmpty() ? u"По умолчанию"_q : dom;
					if (CurrentConfig().wsProxyEnabled) {
						PixelGram::WsProxy::Restart();
					}
					controller()->showToast(dom.isEmpty()
						? u"Возвращены зеркала по умолчанию"_q
						: u"Домен WS-Proxy сохранён"_q);
					box->closeBox();
				});
				box->addButton(rpl::single(u"Отмена"_q), [=] { box->closeBox(); });
			}));
		});

		const auto fullSecret = PixelGram::WsProxy::FullSecret();
		const auto shortSecret = (fullSecret.size() > 16)
			? (fullSecret.left(8) + u"..."_q + fullSecret.right(8))
			: fullSecret;
		const auto secretBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Секрет"_q),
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
			controller()->showToast(u"Секрет скопирован в буфер (очистится через 45 сек.)"_q);
			QTimer::singleShot(45000, this, [secret] {
				const auto cb = QGuiApplication::clipboard();
				if (cb && cb->text() == secret) {
					cb->clear();
				}
			});
		});

		const auto applyBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Применить прокси в Telegram"_q),
			st::settingsButton);
		applyBtn->setClickedCallback([=] {
			UrlClickHandler::Open(PixelGram::WsProxy::ProxyLink());
		});

		const auto copyLinkBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Скопировать ссылку tg://proxy"_q),
			st::settingsButton);
		copyLinkBtn->setClickedCallback([=] {
			const auto link = PixelGram::WsProxy::ProxyLink();
			QGuiApplication::clipboard()->setText(link);
			controller()->showToast(u"Ссылка tg://proxy скопирована"_q);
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
		return rpl::single(u"Link Guard (Защита ссылок)"_q);
	}

private:
	void setupContent() {
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		auto &cfg = CurrentConfig();

		// 1. Checks
		Ui::AddSubsectionTitle(content, rpl::single(u"Проверка ссылок"_q));

		AddToggle(content, rpl::single(u"Проверять перед открытием"_q), cfg.linkGuardCheckEnabled, [](bool val) {
			CurrentConfig().linkGuardCheckEnabled = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Показывать разбор: Всегда (иначе только при подозрении)"_q), (cfg.linkGuardShowMode == 1), [](bool val) {
			CurrentConfig().linkGuardShowMode = val ? 1 : 0;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Разворачивать короткие ссылки"_q), cfg.linkGuardExpandShort, [](bool val) {
			CurrentConfig().linkGuardExpandShort = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Узнавать возраст домена (RDAP)"_q), cfg.linkGuardCheckAge, [](bool val) {
			CurrentConfig().linkGuardCheckAge = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 2. Anti-tracker
		Ui::AddSubsectionTitle(content, rpl::single(u"Антитрекер"_q));

		AddToggle(content, rpl::single(u"Чистить метки при переходе"_q), cfg.linkGuardCleanOnOpen, [](bool val) {
			CurrentConfig().linkGuardCleanOnOpen = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Чистить метки в моих сообщениях"_q), cfg.linkGuardCleanOutgoing, [](bool val) {
			CurrentConfig().linkGuardCleanOutgoing = val;
			SaveConfig();
		});

		AddToggle(content, rpl::single(u"Агрессивная чистка (ref, si, spm, from)"_q), cfg.linkGuardAggressive, [](bool val) {
			CurrentConfig().linkGuardAggressive = val;
			SaveConfig();
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 3. Database
		Ui::AddSubsectionTitle(content, rpl::single(u"База мошеннических сайтов"_q));

		AddToggle(content, rpl::single(u"Проверять по базе мошеннических сайтов"_q), cfg.linkGuardUseDatabase, [](bool val) {
			CurrentConfig().linkGuardUseDatabase = val;
			SaveConfig();
		});

		const auto dbStatusBtn = AddButtonWithLabel(
			content,
			rpl::single(u"Обновить базу"_q),
			rpl::single(PixelGram::LinkGuard::DatabaseStatus(false)),
			st::settingsButton,
			{ &st::menuIconManage });
		dbStatusBtn->setClickedCallback([=] {
			controller()->showToast(u"Проверяю обновления базы…"_q);
			const auto guard = base::make_weak(controller());
			PixelGram::LinkGuard::RefreshDatabase(true, [guard](bool success, int count) {
				const auto strong = guard.get();
				if (!strong) {
					return;
				}
				if (success) {
					strong->showToast(u"База обновлена (%1 записей)"_q.arg(count));
				} else {
					strong->showToast(u"Не удалось обновить базу"_q);
				}
			});
		});

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 4. Whitelist
		Ui::AddSubsectionTitle(content, rpl::single(u"Исключения (Доверенные домены)"_q));

		const auto addDomainBtn = AddButtonWithIcon(
			content,
			rpl::single(u"+ Добавить домен в исключения"_q),
			st::settingsButton,
			{ &st::menuIconManage });
		addDomainBtn->setClickedCallback([=] {
			controller()->show(Box([=](not_null<Ui::GenericBox*> box) {
				box->setTitle(rpl::single(u"Новый домен"_q));
				const auto input = box->addRow(object_ptr<Ui::InputField>(
					box,
					st::defaultInputField,
					rpl::single(u"example.com"_q)));
				box->addButton(rpl::single(u"Добавить"_q), [=] {
					const auto dom = input->getLastText().trimmed();
					if (!dom.isEmpty()) {
						PixelGram::LinkGuard::AddWhitelistDomain(dom);
						controller()->showToast(u"%1 добавлен в исключения"_q.arg(dom));
					}
					box->closeBox();
				});
				box->addButton(rpl::single(u"Отмена"_q), [=] { box->closeBox(); });
			}));
		});

		for (const auto &domain : cfg.linkGuardWhitelist) {
			const auto btn = AddButtonWithLabel(
				content,
				rpl::single(domain),
				rpl::single(u"Удалить"_q),
				st::settingsButton,
				{ &st::menuIconDelete });
			btn->setClickedCallback([=] {
				PixelGram::LinkGuard::RemoveWhitelistDomain(domain);
				controller()->showToast(u"%1 удалён из исключений"_q.arg(domain));
			});
		}

		Ui::AddSkip(content, 12);
		Ui::AddDivider(content);
		Ui::AddSkip(content, 8);

		// 5. Statistics
		Ui::AddSubsectionTitle(content, rpl::single(u"Статистика"_q));

		AddButtonWithLabel(
			content,
			rpl::single(u"Вырезано меток слежения"_q),
			rpl::single(QString::number(cfg.linkGuardStatsCleaned)),
			st::settingsButtonNoIcon,
			{});

		AddButtonWithLabel(
			content,
			rpl::single(u"Предупреждений показано"_q),
			rpl::single(QString::number(cfg.linkGuardStatsWarned)),
			st::settingsButtonNoIcon,
			{});

		const auto resetStatsBtn = AddButtonWithIcon(
			content,
			rpl::single(u"Сбросить счётчики"_q),
			st::settingsButton,
			{ &st::menuIconDelete });
		resetStatsBtn->setClickedCallback([=] {
			PixelGram::LinkGuard::ResetStats();
			controller()->showToast(u"Счётчики сброшены"_q);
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

void ShowPeerSpyArchive(
		not_null<Window::SessionController*> controller,
		uint64 peerId,
		const QString &peerTitle) {
	gArchivePeerFilterId = peerId;
	gArchivePeerFilterTitle = peerTitle;
	controller->showSettings(PixelGramSpyArchiveId());
}

} // namespace Settings
