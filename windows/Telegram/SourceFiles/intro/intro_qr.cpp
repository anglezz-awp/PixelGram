/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "intro/intro_qr.h"

#include "base/unixtime.h"
#include "boxes/abstract_box.h"
#include "core/application.h"
#include "core/core_cloud_password.h"
#include "core/update_checker.h"
#include "data/components/passkeys.h"
#include "data/data_passkey_deserialize.h"
#include "intro/intro_password_check.h"
#include "intro/intro_phone.h"
#include "intro/intro_widget.h"
#include "lang/lang_keys.h"
#include "main/main_account.h"
#include "main/main_app_config.h"
#include "settings/pixelgram_settings.h"
#include "ui/pixelgram_m3_scheme.h"
#include "platform/platform_webauthn.h"
#include "qr/qr_generate.h"
#include "ui/boxes/confirm_box.h"
#include "ui/effects/radial_animation.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/labels.h"
#include "ui/wrap/vertical_layout.h"
#include "ui/painter.h"

#include "styles/style_intro.h"

#include <QtCore/QtMath>
#include <QtGui/QPainterPath>
#include <algorithm>
#include <cmath>

namespace Intro {
namespace details {
namespace {

[[nodiscard]] QColor BlendQrColor(const QColor &a, const QColor &b, qreal t) {
	const auto k = std::clamp(t, 0.0, 1.0);
	return QColor(
		int(a.red() + (b.red() - a.red()) * k),
		int(a.green() + (b.green() - a.green()) * k),
		int(a.blue() + (b.blue() - a.blue()) * k),
		int(a.alpha() + (b.alpha() - a.alpha()) * k));
}

[[nodiscard]] QPainterPath BuildCloverQrBackground(const QRectF &bounds) {
	QPainterPath path;
	const auto c = bounds.center();
	constexpr int kSteps = 160;
	QPointF unitPts[kSteps + 1];
	qreal maxAbsX = 0.001;
	qreal maxAbsY = 0.001;
	for (int i = 0; i <= kSteps; ++i) {
		const qreal a = (2.0 * M_PI * i) / kSteps;
		// True 4-lobed concave clover (pinched inward on the 4 flat sides, lush rounded corners)
		const qreal r = 0.875 - 0.125 * std::cos(4.0 * a);
		const qreal ux = r * std::cos(a);
		const qreal uy = r * std::sin(a);
		unitPts[i] = QPointF(ux, uy);
		maxAbsX = std::max(maxAbsX, std::abs(ux));
		maxAbsY = std::max(maxAbsY, std::abs(uy));
	}
	// Normalize strictly inside bounds so lush rounded corners never overflow the container
	const qreal scaleX = (bounds.width() * 0.5) / maxAbsX;
	const qreal scaleY = (bounds.height() * 0.5) / maxAbsY;
	for (int i = 0; i <= kSteps; ++i) {
		const qreal x = c.x() + unitPts[i].x() * scaleX;
		const qreal y = c.y() + unitPts[i].y() * scaleY;
		if (i == 0) path.moveTo(x, y);
		else path.lineTo(x, y);
	}
	path.closeSubpath();
	return path;
}

void PaintScallopedShape(
		QPainter &p,
		QPointF center,
		qreal radius,
		int lobes,
		qreal amp,
		const QColor &color) {
	QPainterPath path;
	constexpr int kSteps = 64;
	for (int i = 0; i <= kSteps; ++i) {
		const qreal a = (2.0 * M_PI * i) / kSteps;
		const qreal r = radius * (1.0 + amp * std::cos(lobes * a));
		const qreal x = center.x() + r * std::cos(a);
		const qreal y = center.y() + r * std::sin(a);
		if (i == 0) path.moveTo(x, y);
		else path.lineTo(x, y);
	}
	path.closeSubpath();
	p.setPen(Qt::NoPen);
	p.setBrush(color);
	p.drawPath(path);
}

void PaintRoundedHexagon(
		QPainter &p,
		QPointF center,
		qreal radius,
		const QColor &color) {
	QPainterPath path;
	constexpr int kSides = 6;
	QPointF pts[kSides];
	for (int i = 0; i < kSides; ++i) {
		const qreal a = (M_PI / 3.0) * i - M_PI / 6.0;
		pts[i] = QPointF(center.x() + radius * std::cos(a), center.y() + radius * std::sin(a));
	}
	for (int i = 0; i < kSides; ++i) {
		const auto prev = pts[(i + kSides - 1) % kSides];
		const auto curr = pts[i];
		const auto next = pts[(i + 1) % kSides];
		const auto p1 = curr + (prev - curr) * 0.24;
		const auto p2 = curr + (next - curr) * 0.24;
		if (i == 0) path.moveTo(p1);
		else path.lineTo(p1);
		path.quadTo(curr, p2);
	}
	path.closeSubpath();
	p.setPen(Qt::NoPen);
	p.setBrush(color);
	p.drawPath(path);
}

[[nodiscard]] QColor ToVibrantDarkInk(const QColor &c, int targetLightness, int minSat = 90) {
	if (!c.isValid()) {
		return QColor(98, 56, 28);
	}
	int h = 0, s = 0, l = 0, a = 255;
	c.getHsl(&h, &s, &l, &a);
	if (h < 0) {
		// Monochrome/achromatic theme
		return QColor::fromHsl(0, 0, std::clamp(targetLightness, 36, 78));
	}
	const int sat = std::clamp(std::max(s, minSat), 0, 220);
	const int lit = std::clamp(targetLightness, 38, 82);
	return QColor::fromHsl(h, sat, lit);
}

[[nodiscard]] QColor QrSurfaceColor() {
	const auto &roles = PixelGram::CurrentM3Roles();
	if (roles.primary.isValid()) {
		return BlendQrColor(QColor(248, 243, 239), roles.primary, 0.13);
	}
	return QColor(246, 241, 238);
}

[[nodiscard]] QColor QrInkPrimary() {
	const auto &roles = PixelGram::CurrentM3Roles();
	return roles.primary.isValid()
		? ToVibrantDarkInk(roles.primary, 66, 125)
		: QColor(112, 62, 26);
}

[[nodiscard]] QColor QrInkSecondary() {
	const auto &roles = PixelGram::CurrentM3Roles();
	if (roles.secondary.isValid()) {
		return ToVibrantDarkInk(roles.secondary, 78, 80);
	}
	return QColor(102, 82, 66);
}

[[nodiscard]] QColor QrInkTertiary() {
	const auto &roles = PixelGram::CurrentM3Roles();
	if (roles.tertiary.isValid()) {
		return ToVibrantDarkInk(roles.tertiary, 72, 105);
	}
	return QColor(78, 96, 58);
}

[[nodiscard]] QImage TelegramQrExact(const Qr::Data &data, int sidePx, qreal centerCutoutRatio) {
	const auto n = data.size;
	auto result = QImage(sidePx, sidePx, QImage::Format_ARGB32_Premultiplied);
	result.fill(Qt::transparent);
	if (n <= 0 || int(data.values.size()) < n * n) {
		return result;
	}
	const qreal cell = qreal(sidePx) / qreal(n);
	const qreal halfSide = sidePx * 0.5;
	const qreal cutoutR = sidePx * centerCutoutRatio;

	const auto at = [&](int x, int y) {
		return (x >= 0 && y >= 0 && x < n && y < n) && data.values[y * n + x];
	};
	const auto inFinderZone = [&](int x, int y) {
		return (x < 8 && y < 8)
			|| (x >= n - 8 && y < 8)
			|| (x < 8 && y >= n - 8);
	};
	const auto inFinder = [&](int x, int y) {
		return (x < 7 && y < 7)
			|| (x >= n - 7 && y < 7)
			|| (x < 7 && y >= n - 7);
	};
	const auto inCenterCutout = [&](int x, int y) {
		const qreal cx = (x + 0.5) * cell - halfSide;
		const qreal cy = (y + 0.5) * cell - halfSide;
		return (cx * cx + cy * cy) < (cutoutR * cutoutR);
	};

	if (!PixelGram::CurrentConfig().materialQrCode) {
		auto pixel = st::introQrPixel;
		const auto max = st::introQrMaxSize;
		if (max > 0 && data.size * pixel > max) {
			pixel = std::max(max / data.size, 1);
		}
		const auto qr = Qr::Generate(data, pixel * style::DevicePixelRatio(), Qt::black);
		auto classic = QImage(qr.size(), QImage::Format_ARGB32_Premultiplied);
		classic.fill(Qt::white);
		{
			auto cp = QPainter(&classic);
			cp.drawImage(QRect(QPoint(), qr.size()), qr);
		}
		return classic;
	}

	const auto inkPrimary = QrInkPrimary();
	const auto inkSecondary = QrInkSecondary();
	const auto inkTertiary = QrInkTertiary();
	auto faintDecor = inkSecondary;
	faintDecor.setAlpha(22);

	const auto pickAccent = [&](int x, int y) -> const QColor& {
		const auto h = (x * 31 + y * 17 + (x ^ y) * 7) & 15;
		if (h < 9) return inkPrimary;
		if (h < 13) return inkSecondary;
		return inkTertiary;
	};

	auto p = QPainter(&result);
	PainterHighQualityEnabler hq(p);
	p.setPen(Qt::NoPen);

	// 1. Subtle decorative dots/squares in empty grid cells (very low opacity, zero scanner impact)
	for (int y = 0; y < n; ++y) {
		for (int x = 0; x < n; ++x) {
			if (at(x, y) || inFinderZone(x, y) || inCenterCutout(x, y)) {
				continue;
			}
			p.setBrush(faintDecor);
			const qreal inset = cell * 0.16;
			const QRectF r(x * cell + inset, y * cell + inset, cell - 2 * inset, cell - 2 * inset);
			if (((x * 3 + y * 5) & 3) == 0) {
				p.drawEllipse(r);
			} else {
				p.drawRoundedRect(r, r.width() * 0.28, r.height() * 0.28);
			}
		}
	}

	// 2. 3 circular Material 3 finder eyes: thin outer ring + scalloped cookie center in primary
	const QPoint finders[3] = { { 0, 0 }, { n - 7, 0 }, { 0, n - 7 } };
	for (const auto &f : finders) {
		const QPointF center((f.x() + 3.5) * cell, (f.y() + 3.5) * cell);
		QPainterPath ring;
		ring.addEllipse(center, 3.5 * cell, 3.5 * cell);
		QPainterPath hole;
		hole.addEllipse(center, 2.65 * cell, 2.65 * cell);
		p.setBrush(inkPrimary);
		p.drawPath(ring.subtracted(hole));
		PaintScallopedShape(p, center, 1.56 * cell, 8, 0.11, inkPrimary);
	}

	// 3. Data modules: first detect 2x2 solid blocks -> cookies, hexagons, clovers, circles
	std::vector<bool> visited(n * n, false);
	const auto canUse = [&](int x, int y) {
		return at(x, y) && !inFinder(x, y) && !inCenterCutout(x, y) && !visited[y * n + x];
	};

	for (int y = 0; y + 1 < n; ++y) {
		for (int x = 0; x + 1 < n; ++x) {
			if (canUse(x, y) && canUse(x + 1, y) && canUse(x, y + 1) && canUse(x + 1, y + 1)) {
				visited[y * n + x] = true;
				visited[y * n + x + 1] = true;
				visited[(y + 1) * n + x] = true;
				visited[(y + 1) * n + x + 1] = true;
				const QPointF c((x + 1.0) * cell, (y + 1.0) * cell);
				const auto &col = pickAccent(x, y);
				const auto kind = (x * 5 + y * 11) % 4;
				if (kind == 0) {
					PaintScallopedShape(p, c, cell * 0.94, 8, 0.11, col);
				} else if (kind == 1) {
					PaintRoundedHexagon(p, c, cell * 0.96, col);
				} else if (kind == 2) {
					PaintScallopedShape(p, c, cell * 0.93, 4, 0.14, col);
				} else {
					p.setBrush(col);
					p.drawEllipse(c, cell * 0.92, cell * 0.92);
				}
			}
		}
	}

	// 4. Remaining data modules: dense horizontal/vertical capsules + varied singles
	for (int y = 0; y < n; ++y) {
		for (int x = 0; x < n; ++x) {
			if (!canUse(x, y)) {
				continue;
			}
			const auto &col = pickAccent(x, y);
			p.setBrush(col);

			// Horizontal capsule (2..4)
			int hRun = 1;
			while (hRun < 4 && (x + hRun) < n && canUse(x + hRun, y)) {
				++hRun;
			}
			if (hRun >= 2) {
				for (int k = 0; k < hRun; ++k) visited[y * n + (x + k)] = true;
				const qreal inset = cell * 0.04;
				const QRectF r(x * cell + inset, y * cell + inset, hRun * cell - 2 * inset, cell - 2 * inset);
				p.drawRoundedRect(r, r.height() * 0.48, r.height() * 0.48);
				continue;
			}

			// Vertical capsule (2..3)
			int vRun = 1;
			while (vRun < 3 && (y + vRun) < n && canUse(x, y + vRun)) {
				++vRun;
			}
			if (vRun >= 2) {
				for (int k = 0; k < vRun; ++k) visited[(y + k) * n + x] = true;
				const qreal inset = cell * 0.04;
				const QRectF r(x * cell + inset, y * cell + inset, cell - 2 * inset, vRun * cell - 2 * inset);
				p.drawRoundedRect(r, r.width() * 0.48, r.width() * 0.48);
				continue;
			}

			// Single module: circle, rounded square, or mini hexagon
			visited[y * n + x] = true;
			const qreal inset = cell * 0.04;
			const QRectF r(x * cell + inset, y * cell + inset, cell - 2 * inset, cell - 2 * inset);
			const auto kind = (x * 7 + y * 3) % 3;
			if (kind == 0) {
				p.drawEllipse(r);
			} else if (kind == 1) {
				p.drawRoundedRect(r, r.width() * 0.32, r.height() * 0.32);
			} else {
				PaintRoundedHexagon(p, r.center(), r.width() * 0.52, col);
			}
		}
	}
	return result;
}

[[nodiscard]] QImage TelegramQr(const Qr::Data &data, int targetSidePx) {
	Expects(data.size > 0);
	const auto ratio = style::DevicePixelRatio();
	// Reserve clean circular cutout for center logo (+6px margin)
	const qreal cutoutRatio = (st::introQrCenterSize * 0.5 + style::ConvertScale(6))
		/ std::max<qreal>(targetSidePx, 1.0);
	auto img = TelegramQrExact(data, targetSidePx * ratio, cutoutRatio);
	img.setDevicePixelRatio(ratio);
	return img;
}

[[nodiscard]] QColor QrActiveColor() {
	if (!PixelGram::CurrentConfig().materialQrCode) {
		return QColor(0x40, 0xA7, 0xE3);
	}
	const auto &roles = PixelGram::CurrentM3Roles();
	if (roles.primary.isValid()) {
		return QrInkPrimary();
	}
	return QColor(0x40, 0xA7, 0xE3);
}

[[nodiscard]] not_null<Ui::RpWidget*> PrepareQrWidget(
		not_null<QWidget*> parent,
		rpl::producer<QByteArray> codes,
		rpl::producer<bool> active) {
	struct State {
		explicit State(Fn<void()> callback)
		: waiting(callback, st::defaultInfiniteRadialAnimation) {
		}

		QImage previous;
		QImage qr;
		QImage center;
		Ui::Animations::Simple shown;
		Ui::InfiniteRadialAnimation waiting;
	};
	auto qrs = std::move(
		codes
	) | rpl::map([](const QByteArray &code) {
		return Qr::Encode(code, Qr::Redundancy::High);
	});
	auto palettes = rpl::single(rpl::empty) | rpl::then(
		style::PaletteChanged()
	);
	class QrWidget final : public Ui::RpWidget {
	public:
		using RpWidget::RpWidget;

		QAccessible::Role accessibilityRole() override {
			return QAccessible::Role::Graphic;
		}
		QString accessibilityName() override {
			return tr::lng_intro_qr_title(tr::now);
		}

	};
	auto result = Ui::CreateChild<QrWidget>(parent.get());
	const auto state = result->lifetime().make_state<State>(
		[=] { result->update(); });
	state->waiting.start();
	const auto bgSide = st::introQrMaxSize + 2 * st::introQrBackgroundSkip;
	const auto qrTargetSide = int(bgSide * 0.72);
	result->resize(bgSide, bgSide);
	rpl::combine(
		std::move(qrs),
		rpl::duplicate(palettes)
	) | rpl::map([qrTargetSide](const Qr::Data &code, const auto &) {
		return TelegramQr(code, qrTargetSide);
	}) | rpl::on_next([=](QImage &&image) {
		state->previous = std::move(state->qr);
		state->qr = std::move(image);
		state->waiting.stop();
		state->shown.stop();
		state->shown.start(
			[=] { result->update(); },
			0.,
			1.,
			st::fadeWrapDuration);
	}, result->lifetime());
	std::move(
		palettes
	) | rpl::map([] {
		return TelegramLogoImage();
	}) | rpl::on_next([=](QImage &&image) {
		state->center = std::move(image);
	}, result->lifetime());
	std::move(
		active
	) | rpl::on_next([=](bool active) {
		if (active) {
			state->previous = QImage();
			state->qr = QImage();
			state->shown.stop();
			state->waiting.start();
		} else {
			state->waiting.stop(anim::type::instant);
		}
		result->update();
	}, result->lifetime());
	result->paintRequest(
	) | rpl::on_next([=](QRect clip) {
		auto p = QPainter(result);
		const auto has = !state->qr.isNull();
		const auto shown = has ? state->shown.value(1.) : 0.;
		const auto size = QSize(qrTargetSide, qrTargetSide);
		const auto qr = QRect(
			(result->width() - size.width()) / 2,
			(result->height() - size.height()) / 2,
			size.width(),
			size.height());
		auto hq = PainterHighQualityEnabler(p);
		p.setPen(Qt::NoPen);
		const auto materialQr = PixelGram::CurrentConfig().materialQrCode;
		const auto bgRect = QRectF(result->rect()).adjusted(2, 2, -2, -2);
		if (materialQr) {
			p.setBrush(QrSurfaceColor());
			const auto cloverPath = BuildCloverQrBackground(bgRect);
			p.drawPath(cloverPath);

			// Subtle decorative micro-dots around the clover quiet zone edges
			{
				p.save();
				p.setClipPath(cloverPath);
				auto edgeDecor = QrInkSecondary();
				edgeDecor.setAlpha(20);
				p.setBrush(edgeDecor);
				const qreal step = std::max<qreal>(qrTargetSide / 24.0, 5.0);
				const auto quietInner = QRectF(qr).marginsAdded({ step * 0.6, step * 0.6, step * 0.6, step * 0.6 });
				for (qreal yy = bgRect.top() + step * 1.4; yy < bgRect.bottom() - step; yy += step * 1.45) {
					for (qreal xx = bgRect.left() + step * 1.4; xx < bgRect.right() - step; xx += step * 1.45) {
						if (quietInner.contains(xx, yy)) {
							continue;
						}
						const int hash = (int(xx) * 13 + int(yy) * 29) & 7;
						if (hash < 4) {
							const qreal r = step * (hash == 0 ? 0.34 : 0.24);
							p.drawEllipse(QPointF(xx, yy), r, r);
						} else if (hash == 4) {
							const qreal s = step * 0.48;
							p.drawRoundedRect(QRectF(xx - s * 0.5, yy - s * 0.5, s, s), s * 0.3, s * 0.3);
						}
					}
				}
				p.restore();
			}
		} else {
			const auto radius = st::introQrBackgroundRadius;
			const auto skip = st::introQrBackgroundSkip;
			p.setBrush(Qt::white);
			p.drawRoundedRect(
				qr.marginsAdded({ skip, skip, skip, skip }),
				radius,
				radius);
		}
		if (!state->qr.isNull()) {
			if (shown == 1.) {
				state->previous = QImage();
			} else if (!state->previous.isNull()) {
				p.drawImage(qr, state->previous);
			}
			p.setOpacity(shown);
			p.drawImage(qr, state->qr);
			p.setOpacity(1.);
		}
		const auto rect = QRect(
			(result->width() - st::introQrCenterSize) / 2,
			(result->height() - st::introQrCenterSize) / 2,
			st::introQrCenterSize,
			st::introQrCenterSize);
		p.drawImage(rect, state->center);
		if (!anim::Disabled() && state->waiting.animating()) {
			auto hq = PainterHighQualityEnabler(p);
			const auto line = st::radialLine;
			const auto radial = state->waiting.computeState();
			auto pen = QPen(QrActiveColor());
			pen.setWidth(line);
			pen.setCapStyle(Qt::RoundCap);
			p.setOpacity(radial.shown * (1. - shown));
			p.setPen(pen);
			p.drawArc(
				rect.marginsAdded({ line, line, line, line }),
				radial.arcFrom,
				radial.arcLength);
			p.setOpacity(1.);
		}
	}, result->lifetime());
	return result;
}

} // namespace

QrWidget::QrWidget(
	QWidget *parent,
	not_null<Main::Account*> account,
	not_null<Data*> data)
: Step(parent, account, data)
, _refreshTimer([=] { refreshCode(); }) {
	setTitleText(rpl::single(QString()));
	setDescriptionText(rpl::single(QString()));
	setErrorCentered(true);

	cancelNearestDcRequest();

	account->mtpUpdates(
	) | rpl::on_next([=](const MTPUpdates &updates) {
		checkForTokenUpdate(updates);
	}, lifetime());

	setupControls();
	account->mtpMainSessionValue(
	) | rpl::on_next([=](not_null<MTP::Instance*> instance) {
		cancelled();
		if (&api().instance() != instance) {
			apiClear();
		}
		refreshCode();
	}, lifetime());

	account->appConfig().value(
	) | rpl::filter([=] {
		return !_passkey;
	}) | rpl::on_next([=] {
		setupPasskeyLink();
	}, lifetime());
}

QString QrWidget::accessibilityName() {
	return tr::lng_intro_qr_title(tr::now);
}

QString QrWidget::accessibilityDescription() {
	const auto phrases = {
		tr::lng_intro_qr_step1,
		tr::lng_intro_qr_step2,
		tr::lng_intro_qr_step3,
	};
	auto result = QString();
	auto index = 0;
	for (const auto &phrase : phrases) {
		result.append(QString::number(++index)).append(". ").append(phrase(tr::now)).append('\n');
	}
	return result;
}

int QrWidget::errorTop() const {
	return contentTop() + st::introQrErrorTop;
}

void QrWidget::checkForTokenUpdate(const MTPUpdates &updates) {
	updates.match([&](const MTPDupdateShort &data) {
		checkForTokenUpdate(data.vupdate());
	}, [&](const MTPDupdates &data) {
		for (const auto &update : data.vupdates().v) {
			checkForTokenUpdate(update);
		}
	}, [&](const MTPDupdatesCombined &data) {
		for (const auto &update : data.vupdates().v) {
			checkForTokenUpdate(update);
		}
	}, [](const auto &) {});
}

void QrWidget::checkForTokenUpdate(const MTPUpdate &update) {
	update.match([&](const MTPDupdateLoginToken &data) {
		if (_requestId) {
			_forceRefresh = true;
		} else {
			_refreshTimer.cancel();
			refreshCode();
		}
	}, [](const auto &) {});
}

void QrWidget::submit() {
	goNextOrBack<PhoneWidget>();
}

rpl::producer<QString> QrWidget::nextButtonText() const {
	return rpl::single(QString());
}

void QrWidget::setupControls() {
	const auto code = PrepareQrWidget(
		this,
		_qrCodes.events(),
		_qrActive.events());
	const auto qrTopShift = style::ConvertScale(10);
	const auto belowQrShift = style::ConvertScale(16);
	rpl::combine(
		sizeValue(),
		code->widthValue()
	) | rpl::on_next([=](QSize size, int codeWidth) {
		code->moveToLeft(
			(size.width() - codeWidth) / 2,
			contentTop() + st::introQrTop - qrTopShift);
	}, code->lifetime());

	const auto title = Ui::CreateChild<Ui::FlatLabel>(
		this,
		tr::lng_intro_qr_title(),
		st::introQrTitle);
	rpl::combine(
		sizeValue(),
		title->widthValue()
	) | rpl::on_next([=](QSize size, int titleWidth) {
		title->resizeToWidth(st::introQrTitleWidth);
		const auto oneLine = st::introQrTitle.style.font->height;
		const auto topDelta = (title->height() - oneLine);
		title->moveToLeft(
			(size.width() - title->width()) / 2,
			contentTop() + st::introQrTitleTop - topDelta + belowQrShift);
	}, title->lifetime());

	const auto steps = Ui::CreateChild<Ui::VerticalLayout>(this);
	const auto texts = {
		tr::lng_intro_qr_step1,
		tr::lng_intro_qr_step2,
		tr::lng_intro_qr_step3,
	};
	auto index = 0;
	for (const auto &text : texts) {
		const auto label = steps->add(
			object_ptr<Ui::FlatLabel>(
				steps,
				text(tr::rich),
				st::introQrStep),
			st::introQrStepMargins);
		const auto number = Ui::CreateChild<Ui::FlatLabel>(
			steps,
			rpl::single(tr::semibold(QString::number(++index) + ".")),
			st::defaultFlatLabel);
		rpl::combine(
			number->widthValue(),
			label->positionValue()
		) | rpl::on_next([=](int width, QPoint position) {
			number->moveToLeft(
				position.x() - width - st::normalFont->spacew,
				position.y());
		}, number->lifetime());
	}
	steps->resizeToWidth(st::introQrLabelsWidth);
	rpl::combine(
		sizeValue(),
		steps->widthValue()
	) | rpl::on_next([=](QSize size, int stepsWidth) {
		steps->moveToLeft(
			(size.width() - stepsWidth) / 2,
			contentTop() + st::introQrStepsTop + belowQrShift);
	}, steps->lifetime());

	_skip = Ui::CreateChild<Ui::LinkButton>(
		this,
		tr::lng_intro_qr_phone(tr::now));
	rpl::combine(
		sizeValue(),
		_skip->widthValue()
	) | rpl::on_next([=](QSize size, int skipWidth) {
		_skip->moveToLeft(
			(size.width() - skipWidth) / 2,
			contentTop() + st::introQrSkipTop + belowQrShift);
	}, _skip->lifetime());

	_skip->setClickedCallback([=] { submit(); });
}

void QrWidget::setupPasskeyLink() {
	Expects(!_passkey);

	if (!account().appConfig().settingsDisplayPasskeys()
		|| !Platform::WebAuthn::IsSupported()) {
		return;
	}
	_passkey = Ui::CreateChild<Ui::LinkButton>(
		this,
		tr::lng_intro_qr_passkey(tr::now));
	_passkey->show();
	rpl::combine(
		sizeValue(),
		_passkey->widthValue()
	) | rpl::on_next([=](QSize size, int passkeyWidth) {
		_passkey->moveToLeft(
			(size.width() - passkeyWidth) / 2,
			(contentTop()
				+ st::introQrSkipTop
				+ style::ConvertScale(16)
				+ 1.5 * st::normalFont->height));
	}, _passkey->lifetime());

	_passkey->setClickedCallback([=] {
		const auto attempt = [=](
				const ::Data::Passkey::LoginData &loginData) {
			const auto initialDc = _passkeyLoginDc;
			auto doneNative = [=](Platform::WebAuthn::LoginResult result) {
				if (result.userHandle.isEmpty()) {
					using Error = Platform::WebAuthn::Error;
					if (result.error == Error::UnsignedBuild) {
						showError(
							tr::lng_settings_passkeys_unsigned_error());
					} else if (result.error == Error::Native) {
						showError(tr::lng_passkey_error_login());
					}
					return;
				}
				::Data::FinishPasskeyLogin(
					api(),
					initialDc,
					result,
					[=](const MTPauth_Authorization &auth) { done(auth); },
					[=](QString error) {
						_passkeyLoginData = std::nullopt;
						if (error == u"SESSION_PASSWORD_NEEDED"_q) {
							sendCheckPasswordRequest();
						} else {
							showError(rpl::single(error));
						}
					});
			};
			Platform::WebAuthn::Login(
				this,
				loginData,
				crl::guard(this, std::move(doneNative)));
		};
		if (_passkeyLoginData
			&& (crl::now() - _passkeyLoginTime
				< crl::time(_passkeyLoginData->timeout))) {
			attempt(*_passkeyLoginData);
		} else {
			_passkeyLoginData = std::nullopt;
			const auto initedDc = api().instance().mainDcId();
			::Data::InitPasskeyLogin(api(), [=](
				const ::Data::Passkey::LoginData &loginData) {
				_passkeyLoginData = loginData;
				_passkeyLoginTime = crl::now();
				_passkeyLoginDc = initedDc;
				attempt(loginData);
			});
		}
	});
}

void QrWidget::refreshCode() {
	if (_requestId || _stopped) {
		return;
	}
	_requestId = api().request(MTPauth_ExportLoginToken(
		MTP_int(ApiId),
		MTP_string(ApiHash),
		MTP_vector<MTPlong>(0)
	)).done([=](const MTPauth_LoginToken &result) {
		handleTokenResult(result);
	}).fail([=](const MTP::Error &error) {
		showTokenError(error);
	}).send();
}

void QrWidget::handleTokenResult(const MTPauth_LoginToken &result) {
	result.match([&](const MTPDauth_loginToken &data) {
		_requestId = 0;
		showToken(data.vtoken().v);

		if (base::take(_forceRefresh)) {
			refreshCode();
		} else {
			const auto left = data.vexpires().v - base::unixtime::now();
			_refreshTimer.callOnce(std::max(left, 1) * crl::time(1000));
		}
	}, [&](const MTPDauth_loginTokenMigrateTo &data) {
		importTo(data.vdc_id().v, data.vtoken().v);
	}, [&](const MTPDauth_loginTokenSuccess &data) {
		done(data.vauthorization());
	});
}

void QrWidget::showTokenError(const MTP::Error &error) {
	_requestId = 0;
	if (error.type() == u"SESSION_PASSWORD_NEEDED"_q) {
		sendCheckPasswordRequest();
	} else if (base::take(_forceRefresh)) {
		refreshCode();
	} else {
		showError(rpl::single(error.type()));
	}
}

void QrWidget::showToken(const QByteArray &token) {
	const auto encoded = token.toBase64(QByteArray::Base64UrlEncoding);
	_qrCodes.fire_copy("tg://login?token=" + encoded);
}

void QrWidget::importTo(MTP::DcId dcId, const QByteArray &token) {
	Expects(_requestId != 0);

	api().instance().setMainDcId(dcId);
	_requestId = api().request(MTPauth_ImportLoginToken(
		MTP_bytes(token)
	)).done([=](const MTPauth_LoginToken &result) {
		handleTokenResult(result);
	}).fail([=](const MTP::Error &error) {
		showTokenError(error);
	}).toDC(dcId).send();
}

void QrWidget::done(const MTPauth_Authorization &authorization) {
	finish(authorization);
}

void QrWidget::sendCheckPasswordRequest() {
	_requestId = api().request(MTPaccount_GetPassword(
	)).done([=](const MTPaccount_Password &result) {
		result.match([&](const MTPDaccount_password &data) {
			getData()->pwdState = Core::ParseCloudPasswordState(data);
			if (!data.vcurrent_algo() || !data.vsrp_id() || !data.vsrp_B()) {
				LOG(("API Error: No current password received on login."));
				goReplace<QrWidget>(Animate::Forward);
				return;
			} else if (!getData()->pwdState.hasPassword) {
				const auto callback = [=](Fn<void()> &&close) {
					Core::UpdateApplication();
					close();
				};
				Ui::show(Ui::MakeConfirmBox({
					.text = tr::lng_passport_app_out_of_date(),
					.confirmed = callback,
					.confirmText = tr::lng_menu_update(),
				}));
				return;
			}
			goReplace<PasswordCheckWidget>(Animate::Forward);
		});
	}).fail([=](const MTP::Error &error) {
		showTokenError(error);
	}).send();
}

void QrWidget::activate() {
	Step::activate();
	showChildren();

	if (base::take(_stopped)) {
		_qrActive.fire(true);
		refreshCode();
	}
	if (_skip) {
		_skip->setFocus(Qt::OtherFocusReason);
	}
}

void QrWidget::finished() {
	Step::finished();
	_stopped = true;
	_forceRefresh = false;
	_qrActive.fire(false);
	hideError();
	_refreshTimer.cancel();
	apiClear();
	cancelled();
}

void QrWidget::cancelled() {
	api().request(base::take(_requestId)).cancel();
}

QImage TelegramLogoImage() {
	const auto size = QSize(st::introQrCenterSize, st::introQrCenterSize);
	auto result = QImage(
		size * style::DevicePixelRatio(),
		QImage::Format_ARGB32_Premultiplied);
	result.fill(Qt::transparent);
	result.setDevicePixelRatio(style::DevicePixelRatio());
	{
		auto p = QPainter(&result);
		auto hq = PainterHighQualityEnabler(p);
		p.setBrush(QrActiveColor());
		p.setPen(Qt::NoPen);
		p.drawEllipse(QRect(QPoint(), size));
		st::introQrPlane.paintInCenter(p, QRect(QPoint(), size));
	}
	return result;
}

} // namespace details
} // namespace Intro
