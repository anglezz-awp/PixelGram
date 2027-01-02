#include "ui/pixelgram_fx.h"

#include "ui/rp_widget.h"
#include "ui/painter.h"
#include "ui/pixelgram_m3_scheme.h"
#include "settings/pixelgram_settings.h"
#include "settings/pixelgram_performance.h"
#include "ui/effects/animations.h"
#include "ui/widgets/scroll_area.h"
#include "ui/widgets/elastic_scroll.h"
#include "base/event_filter.h"

#include <QtCore/QHash>
#include <QtCore/QPointer>
#include <QtGui/QtEvents>
#include <QtWidgets/QApplication>
#include <QtWidgets/QScrollBar>

#include <vector>
#include <cmath>
#include <algorithm>

namespace PixelGram {
namespace {

class AnimTouOverlay final : public Ui::RpWidget {
public:
	AnimTouOverlay(not_null<QWidget*> parent)
	: RpWidget(parent) {
		setAttribute(Qt::WA_TransparentForMouseEvents);
		setAttribute(Qt::WA_NoSystemBackground);
		resize(parent->size());
		show();

		base::install_event_filter(this, parent, [=](not_null<QEvent*> e) {
			if (e->type() == QEvent::Resize) {
				resize(parent->size());
			}
			return base::EventFilterResult::Continue;
		});
	}

	void addRipple(const QPoint &globalPos) {
		const auto pos = mapFromGlobal(globalPos);
		if (!rect().contains(pos)) {
			return;
		}

		auto ripple = std::make_shared<RippleData>();
		ripple->pos = pos;
		const auto guard = QPointer<AnimTouOverlay>(this);
		ripple->anim.start([guard] {
			if (guard) {
				guard->update();
			}
		}, 0., 1., 380, anim::easeOutCirc);

		_ripples.push_back(ripple);
		update();
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		_ripples.erase(
			std::remove_if(_ripples.begin(), _ripples.end(), [](const auto &r) {
				return !r->anim.animating() && r->anim.value(1.) >= 1.;
			}),
			_ripples.end());

		if (_ripples.empty()) {
			return;
		}

		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();

		for (const auto &ripple : _ripples) {
			const auto progress = ripple->anim.value(1.);
			if (progress >= 1.) {
				continue;
			}

			const auto baseRadius = 8. + 52. * progress;
			const auto alpha = (1. - progress);

			p.setBrush(Qt::NoBrush);

			// Chromatic Aberration Rings (inspired by animtou AGSL RuntimeShader)
			// Red channel shift (expansion * 1.06)
			{
				QColor redChan = roles.error;
				redChan.setAlphaF(std::clamp(alpha * 0.22, 0., 1.));
				p.setPen(QPen(redChan, 2.5));
				p.drawEllipse(QPointF(ripple->pos), baseRadius * 1.06, baseRadius * 1.06);
			}

			// Green / Center channel (primary M3 role)
			{
				QColor greenChan = roles.primary;
				greenChan.setAlphaF(std::clamp(alpha * 0.40, 0., 1.));
				p.setPen(QPen(greenChan, 2.0));
				p.drawEllipse(QPointF(ripple->pos), baseRadius, baseRadius);
			}

			// Blue channel shift (compression * 0.94)
			{
				QColor blueChan = roles.secondary;
				blueChan.setAlphaF(std::clamp(alpha * 0.25, 0., 1.));
				p.setPen(QPen(blueChan, 2.0));
				p.drawEllipse(QPointF(ripple->pos), baseRadius * 0.94, baseRadius * 0.94);
			}

			// Soft central liquid glow fill
			{
				QColor fill = roles.primaryContainer;
				fill.setAlphaF(std::clamp((1. - progress) * 0.15, 0., 1.));
				p.setPen(Qt::NoPen);
				p.setBrush(fill);
				p.drawEllipse(QPointF(ripple->pos), baseRadius * 0.7, baseRadius * 0.7);
			}
		}
	}

private:
	struct RippleData {
		QPoint pos;
		Ui::Animations::Simple anim;
	};

	std::vector<std::shared_ptr<RippleData>> _ripples;
};

QHash<QWidget*, QPointer<AnimTouOverlay>> GlobalOverlays;

class SmoothScrollController final {
public:
	struct Hooks {
		Fn<int()> scrollTop;
		Fn<int()> minTop;
		Fn<int()> maxTop;
		Fn<int()> singleStep;
		Fn<void(int)> scrollToY;
	};

	SmoothScrollController(
		not_null<QWidget*> widget,
		QWidget *wheelTarget,
		rpl::producer<int> scrollTopChanges,
		rpl::lifetime &lifetime,
		Hooks hooks)
	: _widget(widget)
	, _hooks(std::move(hooks)) {
		_animation.init([=](crl::time now) {
			return step(now);
		});

		std::move(
			scrollTopChanges
		) | rpl::on_next([=](int value) {
			if (!_applying) {
				stopAndSync(value);
			}
		}, lifetime);

		base::install_event_filter(widget, [=](not_null<QEvent*> e) {
			switch (e->type()) {
			case QEvent::Wheel:
				if (!wheelTarget || wheelTarget == widget.get()) {
					return handleWheel(static_cast<QWheelEvent*>(e.get()));
				}
				break;
			case QEvent::Hide:
			case QEvent::MouseButtonPress:
				stopAndSync();
				break;
			case QEvent::KeyPress: {
				const auto key = static_cast<QKeyEvent*>(e.get())->key();
				if (key == Qt::Key_Up
					|| key == Qt::Key_Down
					|| key == Qt::Key_PageUp
					|| key == Qt::Key_PageDown
					|| key == Qt::Key_Home
					|| key == Qt::Key_End
					|| key == Qt::Key_Space) {
					stopAndSync();
				}
			} break;
			default:
				break;
			}
			return base::EventFilterResult::Continue;
		});

		if (wheelTarget && wheelTarget != widget.get()) {
			base::install_event_filter(widget, wheelTarget, [=](not_null<QEvent*> e) {
				if (e->type() == QEvent::Wheel) {
					return handleWheel(static_cast<QWheelEvent*>(e.get()));
				}
				if (e->type() == QEvent::MouseButtonPress) {
					stopAndSync();
				}
				return base::EventFilterResult::Continue;
			});
		}
	}

private:
	void stopAndSync(int value) {
		_animation.stop();
		_currentY = double(value);
		_targetY = double(value);
		_lastAppliedY = double(value);
	}

	void stopAndSync() {
		stopAndSync(_widget ? _hooks.scrollTop() : 0);
	}

	base::EventFilterResult handleWheel(not_null<QWheelEvent*> ev) {
		if (LiteMode() || !CurrentConfig().smoothInertialScroll || !_widget) {
			stopAndSync();
			return base::EventFilterResult::Continue;
		}
		if (ev->modifiers() != Qt::NoModifier) {
			stopAndSync();
			return base::EventFilterResult::Continue;
		}
		// Preserve native smooth scrolling for touchpads / pixelDelta / phased gestures.
		if (!ev->pixelDelta().isNull() || ev->phase() != Qt::NoScrollPhase) {
			stopAndSync();
			return base::EventFilterResult::Continue;
		}
		const auto angle = ev->angleDelta();
		if (angle.y() == 0 || std::abs(angle.x()) > std::abs(angle.y())) {
			return base::EventFilterResult::Continue;
		}

		const auto minY = _hooks.minTop();
		const auto maxY = _hooks.maxTop();
		if (maxY <= minY) {
			stopAndSync();
			return base::EventFilterResult::Continue;
		}

		const auto singleStep = std::max(_hooks.singleStep(), 12);
		const auto lines = std::max(QApplication::wheelScrollLines(), 1);
		const auto stepPerNotch = double(singleStep * lines);
		const auto deltaY = (-double(angle.y()) / 120.0) * stepPerNotch;

		const auto actualTop = _hooks.scrollTop();
		if ((actualTop <= minY && deltaY < 0.0 && (!_animation.animating() || _targetY <= double(minY)))
			|| (actualTop >= maxY && deltaY > 0.0 && (!_animation.animating() || _targetY >= double(maxY)))) {
			stopAndSync(actualTop);
			return base::EventFilterResult::Continue;
		}

		if (!_animation.animating() || std::abs(double(actualTop) - _lastAppliedY) > 2.0) {
			_currentY = double(actualTop);
			_targetY = double(actualTop);
			_lastAppliedY = double(actualTop);
		} else if ((_targetY - _currentY) * deltaY < 0.0) {
			// Instant direction reversal without fighting leftover inertia.
			_targetY = _currentY;
		}

		const auto maxLead = std::max(double(_widget->height()) * 2.2, 1400.0);
		_targetY = std::clamp(
			_targetY + deltaY,
			std::max(double(minY), _currentY - maxLead),
			std::min(double(maxY), _currentY + maxLead));

		if (std::abs(_targetY - _currentY) < 0.5) {
			stopAndSync(actualTop);
			ev->accept();
			return base::EventFilterResult::Cancel;
		}

		if (!_animation.animating()) {
			_lastTick = crl::now();
			_animation.start();
		}
		ev->accept();
		return base::EventFilterResult::Cancel;
	}

	bool step(crl::time now) {
		if (LiteMode() || !CurrentConfig().smoothInertialScroll || !_widget || !_widget->isVisible()) {
			stopAndSync();
			return false;
		}
		const auto minY = double(_hooks.minTop());
		const auto maxY = double(_hooks.maxTop());
		if (maxY <= minY) {
			stopAndSync();
			return false;
		}
		_targetY = std::clamp(_targetY, minY, maxY);

		const auto dtSec = std::clamp(double(now - _lastTick) / 1000.0, 0.001, 0.05);
		_lastTick = now;

		// Fast exponential ease-out: responsive start, crisp stop, no mushy tail.
		constexpr auto kDecayRate = 18.0;
		const auto alpha = 1.0 - std::exp(-kDecayRate * dtSec);
		_currentY += (_targetY - _currentY) * alpha;

		const auto finished = (std::abs(_targetY - _currentY) < 0.65);
		if (finished) {
			_currentY = _targetY;
		}

		const auto nextInt = std::clamp(int(std::lround(_currentY)), int(minY), int(maxY));
		_lastAppliedY = double(nextInt);
		if (nextInt != _hooks.scrollTop()) {
			_applying = true;
			_hooks.scrollToY(nextInt);
			_applying = false;
			const auto settled = _hooks.scrollTop();
			_lastAppliedY = double(settled);
			if (settled != nextInt) {
				_currentY = double(settled);
				_targetY = double(settled);
				return false;
			}
		}

		const auto atBound = (nextInt <= int(minY) && _targetY <= minY)
			|| (nextInt >= int(maxY) && _targetY >= maxY);
		if (finished || atBound) {
			const auto finalTop = double(_hooks.scrollTop());
			_currentY = finalTop;
			_targetY = finalTop;
			_lastAppliedY = finalTop;
			return false;
		}
		return true;
	}

	QPointer<QWidget> _widget;
	Hooks _hooks;
	Ui::Animations::Basic _animation;
	double _currentY = 0.0;
	double _targetY = 0.0;
	double _lastAppliedY = 0.0;
	crl::time _lastTick = 0;
	bool _applying = false;
};

class RevealVeilOverlay final : public Ui::RpWidget {
public:
	RevealVeilOverlay(not_null<QWidget*> parent)
	: RpWidget(parent) {
		setAttribute(Qt::WA_TransparentForMouseEvents);
		setAttribute(Qt::WA_NoSystemBackground);
		resize(parent->size());
		hide();

		base::install_event_filter(this, parent, [=](not_null<QEvent*> e) {
			if (e->type() == QEvent::Resize) {
				resize(parent->size());
			}
			return base::EventFilterResult::Continue;
		});
	}

	void trigger(float64 startAlpha, crl::time durationMs, bool slideAccent) {
		_startAlpha = startAlpha;
		_slideAccent = slideAccent;
		resize(parentWidget()->size());
		raise();
		show();
		const auto guard = QPointer<RevealVeilOverlay>(this);
		_anim.stop();
		_anim.start([guard] {
			if (!guard) {
				return;
			}
			if (!guard->_anim.animating() && guard->_anim.value(1.) >= 1.) {
				guard->hide();
			} else {
				guard->update();
			}
		}, 0., 1., durationMs, anim::easeOutQuint);
		update();
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		const auto progress = _anim.value(1.);
		if (progress >= 1.) {
			hide();
			return;
		}
		auto p = QPainter(this);
		const auto &roles = CurrentM3Roles();
		auto veil = roles.surface.isValid() ? roles.surface : QColor(20, 20, 24);
		veil.setAlphaF(std::clamp((1. - progress) * _startAlpha, 0., 1.));
		p.fillRect(rect(), veil);
		if (_slideAccent && roles.primary.isValid()) {
			const auto sweepY = int(std::lround(height() * 0.06 * (1. - progress)));
			auto glow = roles.primary;
			glow.setAlphaF(std::clamp((1. - progress) * 0.06, 0., 1.));
			p.fillRect(QRect(0, sweepY, width(), std::max(height() / 5, 24)), glow);
		}
	}

private:
	Ui::Animations::Simple _anim;
	float64 _startAlpha = 0.32;
	bool _slideAccent = false;
};

} // namespace

void InitFxOverlays(not_null<QWidget*> window) {
	auto &overlay = GlobalOverlays[window.get()];
	if (!overlay) {
		AnimTouOverlay *created = Ui::CreateChild<AnimTouOverlay>(window.get());
		overlay = created;
	}
}

void TriggerAnimTouRipple(const QPoint &globalPos) {
	if (LiteMode() || !CurrentConfig().animTouRipples) {
		return;
	}
	AnimTouOverlay *target = nullptr;
	const auto active = QApplication::activeWindow();
	for (auto it = GlobalOverlays.begin(); it != GlobalOverlays.end();) {
		if (it.value().isNull()) {
			it = GlobalOverlays.erase(it);
			continue;
		}
		if (active && it.value()->window() == active) {
			target = it.value().data();
			break;
		}
		if (!target) {
			target = it.value().data();
		}
		++it;
	}
	if (target) {
		target->addRipple(globalPos);
		target->raise();
	}
}

void AttachSmoothScroll(not_null<Ui::ScrollArea*> scroll) {
	if (scroll->property("_pg_smooth_scroll").toBool()) {
		return;
	}
	scroll->setProperty("_pg_smooth_scroll", true);
	const auto raw = scroll.get();
	scroll->lifetime().make_state<SmoothScrollController>(
		scroll,
		scroll->viewport(),
		scroll->scrollTopChanges(),
		scroll->lifetime(),
		SmoothScrollController::Hooks{
			.scrollTop = [=] { return raw->scrollTop(); },
			.minTop = [=] {
				const auto bar = raw->verticalScrollBar();
				return bar ? bar->minimum() : 0;
			},
			.maxTop = [=] {
				const auto bar = raw->verticalScrollBar();
				return bar ? bar->maximum() : raw->scrollTopMax();
			},
			.singleStep = [=] {
				const auto bar = raw->verticalScrollBar();
				return bar ? bar->singleStep() : style::ConvertScale(20);
			},
			.scrollToY = [=](int y) { raw->scrollToY(y); },
		});
}

void AttachSmoothScroll(not_null<Ui::ElasticScroll*> scroll) {
	if (scroll->property("_pg_smooth_scroll").toBool()) {
		return;
	}
	scroll->setProperty("_pg_smooth_scroll", true);
	const auto raw = scroll.get();
	scroll->lifetime().make_state<SmoothScrollController>(
		scroll,
		scroll.get(),
		scroll->scrollTopChanges(),
		scroll->lifetime(),
		SmoothScrollController::Hooks{
			.scrollTop = [=] { return raw->scrollTop(); },
			.minTop = [] { return 0; },
			.maxTop = [=] { return raw->scrollTopMax(); },
			.singleStep = [] { return style::ConvertScale(20); },
			.scrollToY = [=](int y) { raw->scrollToY(y); },
		});
}

QHash<QWidget*, QPointer<RevealVeilOverlay>> GlobalRevealOverlays;

RevealVeilOverlay *EnsureRevealOverlay(not_null<QWidget*> host) {
	for (auto it = GlobalRevealOverlays.begin(); it != GlobalRevealOverlays.end();) {
		if (it.value().isNull()) {
			it = GlobalRevealOverlays.erase(it);
		} else {
			++it;
		}
	}
	auto &slot = GlobalRevealOverlays[host.get()];
	if (!slot) {
		slot = Ui::CreateChild<RevealVeilOverlay>(host.get());
	}
	return slot.data();
}

void TriggerChatSwitchReveal(not_null<QWidget*> host) {
	if (LiteMode() || !CurrentConfig().animChatTransitions) {
		return;
	}
	EnsureRevealOverlay(host)->trigger(0.38, 155, true);
}

void TriggerSoftReveal(not_null<QWidget*> host) {
	if (LiteMode() || !CurrentConfig().animSoftReveal) {
		return;
	}
	EnsureRevealOverlay(host)->trigger(0.30, 210, false);
}

} // namespace PixelGram
