#include "lang/lang_instance.h"
#include "ui/pixelgram_m3_scheme.h"
#include "settings/pixelgram_settings.h"
#include "lang/lang_keys.h"
/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "history/view/history_view_bottom_info.h"

#include "base/unixtime.h"
#include "chat_helpers/emoji_interactions.h"
#include "core/click_handler_types.h"
#include "core/ui_integration.h"
#include "data/data_channel.h"
#include "data/data_message_reactions.h"
#include "data/data_session.h"
#include "history/view/media/history_view_media.h"
#include "history/view/history_view_cursor_state.h"
#include "history/view/history_view_message.h"
#include "history/history.h"
#include "history/history_item.h"
#include "history/history_item_components.h"
#include "history/history_item_helpers.h"
#include "lang/lang_keys.h"
#include "main/main_session.h"
#include "ui/painter.h"
#include "ui/chat/chat_style.h"
#include "ui/chat/message_bubble.h"
#include "ui/effects/reaction_fly_animation.h"
#include "ui/text/custom_emoji_helper.h"
#include "ui/text/format_values.h"
#include "ui/text/text_options.h"
#include "ui/text/text_utilities.h"
#include "window/window_session_controller.h"

#include "styles/style_chat.h"
#include "styles/style_credits.h"

#include <QtGui/QPainter>

namespace HistoryView {
namespace {

QString AntiDeleteTag() {
	const auto &cfg = PixelGram::CurrentConfig();
	if (cfg.antiDeleteMark == PixelGram::AntiDeleteMark::Custom
		&& !cfg.antiDeleteCustomMark.trimmed().isEmpty()) {
		return cfg.antiDeleteCustomMark.trimmed();
	}
	const auto id = Lang::GetInstance().id();
	if (id.startsWith(u"ru"_q) || id.startsWith(u"be"_q) || id.startsWith(u"uk"_q)) {
		return QString::fromUtf8("\xD0\xA3\xD0\xB4\xD0\xB0\xD0\xBB\xD0\xB5\xD0\xBD\xD0\xBE");
	}
	return tr::lng_antidelete_deleted(tr::now);
}

[[nodiscard]] bool ContainsEmojiOrPictograph(const QString &s) {
	for (auto i = 0; i < s.size(); ++i) {
		uint32 cp = s[i].unicode();
		if (s[i].isHighSurrogate() && (i + 1) < s.size() && s[i + 1].isLowSurrogate()) {
			cp = QChar::surrogateToUcs4(s[i], s[i + 1]);
			++i;
		}
		if ((cp >= 0x2600 && cp <= 0x27BF)
			|| (cp >= 0x1F000 && cp <= 0x1FAFF)
			|| cp == 0xFE0F
			|| cp == 0x200D) {
			return true;
		}
	}
	return false;
}

void PaintTrashIcon(QPainter &p, qreal iconX, qreal iconY, qreal iconSize, const QColor &color) {
	const auto s = iconSize / 10.;
	p.setPen(QPen(color, 1.2 * s, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
	p.setBrush(Qt::NoBrush);
	p.drawLine(QPointF(iconX + 3 * s, iconY + 1 * s), QPointF(iconX + 7 * s, iconY + 1 * s));
	p.drawLine(QPointF(iconX + 1 * s, iconY + 3 * s), QPointF(iconX + 9 * s, iconY + 3 * s));
	QPainterPath body;
	body.moveTo(iconX + 2 * s, iconY + 4 * s);
	body.lineTo(iconX + 2.5 * s, iconY + 10.5 * s);
	body.lineTo(iconX + 7.5 * s, iconY + 10.5 * s);
	body.lineTo(iconX + 8 * s, iconY + 4 * s);
	p.drawPath(body);
	p.drawLine(QPointF(iconX + 4 * s, iconY + 5.5 * s), QPointF(iconX + 4 * s, iconY + 9 * s));
	p.drawLine(QPointF(iconX + 6 * s, iconY + 5.5 * s), QPointF(iconX + 6 * s, iconY + 9 * s));
}

void PaintTintedEmojiText(QPainter &p, int x, int y, const QString &text, const QColor &color) {
	const auto dpr = style::DevicePixelRatio();
	const auto w = std::max(1, st::msgDateFont->width(text) + style::ConvertScale(2));
	const auto h = std::max(1, st::msgDateFont->height + style::ConvertScale(2));
	QImage img(w * dpr, h * dpr, QImage::Format_ARGB32_Premultiplied);
	img.setDevicePixelRatio(dpr);
	img.fill(Qt::transparent);
	{
		QPainter ip(&img);
		ip.setRenderHint(QPainter::Antialiasing, true);
		ip.setRenderHint(QPainter::TextAntialiasing, true);
		ip.setFont(st::msgDateFont);
		ip.setPen(Qt::white);
		ip.drawText(0, st::msgDateFont->ascent, text);
		ip.setCompositionMode(QPainter::CompositionMode_SourceIn);
		ip.fillRect(QRect(0, 0, w, h), color);
	}
	p.drawImage(x, y, img);
}

[[nodiscard]] int DeletedBadgeWidth(PixelGram::AntiDeleteMark mark, const QString &text) {
	if (mark == PixelGram::AntiDeleteMark::Hidden) {
		return 0;
	}
	const auto trailingGap = style::ConvertScale(6);
	if (mark == PixelGram::AntiDeleteMark::Emoji) {
		return style::ConvertScale(11) + trailingGap;
	}
	if (mark == PixelGram::AntiDeleteMark::Custom) {
		if (text == u"🗑"_q || text == u"🗑️"_q) {
			return style::ConvertScale(11) + trailingGap;
		}
		if (ContainsEmojiOrPictograph(text)) {
			return st::msgDateFont->width(text) + trailingGap;
		}
	}
	const auto iconSize = style::ConvertScale(10);
	const auto iconGap = style::ConvertScale(3);
	return iconSize + iconGap + st::msgDateFont->width(text) + trailingGap;
}

} // namespace

namespace {

[[nodiscard]] QString SchedulePeriodText(TimeId period) {
	struct Entry {
		TimeId period = 0;
		QString text;
	};
	const auto map = std::vector<Entry>{
		{ 60, u"minutely"_q },
		{ 300, u"5-minutely"_q },
		{ 24 * 60 * 60, tr::lng_repeated_daily(tr::now) },
		{ 7 * 24 * 60 * 60, tr::lng_repeated_weekly(tr::now) },
		{ 14 * 24 * 60 * 60, tr::lng_repeated_biweekly(tr::now) },
		{ 30 * 24 * 60 * 60, tr::lng_repeated_monthly(tr::now) },
		{
			91 * 24 * 60 * 60,
			tr::lng_repeated_every_month(tr::now, lt_count, 3)
		},
		{
			182 * 24 * 60 * 60,
			tr::lng_repeated_every_month(tr::now, lt_count, 6)
		},
		{ 365 * 24 * 60 * 60, tr::lng_repeated_yearly(tr::now) },
	};
	for (const auto &entry : map) {
		if (entry.period >= period) {
			return entry.text;
		}
	}
	return map.back().text;
}

[[nodiscard]] QString FormatMessageTime(QTime time) {
	const auto locale = QLocale();
	if (PixelGram::CurrentConfig().timeWithSeconds) {
		const auto shortFmt = locale.timeFormat(QLocale::ShortFormat);
		const auto hasMeridiem = shortFmt.contains('a', Qt::CaseInsensitive);
		return time.toString(hasMeridiem ? u"h:mm:ss AP"_q : u"HH:mm:ss"_q);
	}
	return locale.toString(time, QLocale::ShortFormat);
}

[[nodiscard]] QString FormatEditedDate(QDateTime sent, QDateTime edited) {
	const auto today = QDateTime::currentDateTime().date();
	const auto time = FormatMessageTime(edited.time());
	if (sent.date() == today && edited.date() == today) {
		return tr::lng_edited_at(tr::now, lt_time, time);
	}
	return tr::lng_edited_on(
		tr::now,
		lt_date,
		langDayOfMonthShort(edited.date()),
		lt_time,
		time);
}

[[nodiscard]] QString ElideAuthor(const QString &author, int width) {
	return (!author.isEmpty() && st::msgDateFont->width(author) > width)
		? st::msgDateFont->elided(author, width)
		: author;
}

void FillDates(BottomInfo::Data &data, not_null<const Element*> view) {
	using Flag = BottomInfo::Data::Flag;
	const auto item = view->data();

	data.date = view->dateTime();
	if (const auto editedDate = view->displayedEditDate()) {
		data.flags |= Flag::Edited;
		if (item->history()->session().messagePrimaryEditedDate()) {
			data.flags |= Flag::EditedPrimary;
			data.editedDate = base::unixtime::parse(editedDate);
		}
	}
	if (IsAnchoredEphemeral(item)) {
		data.flags |= Flag::Updated;
	}
	const auto forwarded = item->Get<HistoryMessageForwarded>();
	if (!forwarded) {
		return;
	} else if (forwarded->savedFromMsgId && forwarded->savedFromDate) {
		data.date = base::unixtime::parse(forwarded->savedFromDate);
		data.flags |= Flag::ForwardedDate;
	} else if (forwarded->originalDate
		&& (view->context() == Context::SavedSublist
			|| item->history()->peer->isSelf())
		&& !item->externalReply()) {
		data.date = base::unixtime::parse(forwarded->originalDate);
		data.flags |= Flag::ForwardedDate;
	}
}

} // namespace

struct BottomInfo::Effect {
	mutable std::unique_ptr<Ui::ReactionFlyAnimation> animation;
	mutable QImage image;
	EffectId id = 0;
};

bool BottomInfo::Data::showsEditedDate() const {
	return (flags & Flag::EditedPrimary)
		&& !(flags & Flag::Updated)
		&& !(flags & Flag::ForwardedDate);
}

bool BottomInfo::Data::showsLongDate() const {
	return showsEditedDate()
		|| (flags & (Flag::ForwardedDate | Flag::FullDate));
}

int64 BottomInfo::Data::shownMinute() const {
	const auto &shown = showsEditedDate() ? editedDate : date;
	if (!shown.isValid()) {
		return 0;
	}
	const auto time = shown.time();
	const auto hours = shown.date().toJulianDay() * 24 + time.hour();
	return hours * 60 + time.minute();
}

BottomInfo::BottomInfo(
	not_null<::Data::Reactions*> reactionsOwner,
	Data &&data)
: _reactionsOwner(reactionsOwner)
, _data(std::move(data)) {
	layout();
}

BottomInfo::~BottomInfo() = default;

void BottomInfo::update(Data &&data, int availableWidth) {
	_data = std::move(data);
	layout();
	if (width() > 0) {
		resizeGetHeight(std::min(maxWidth(), availableWidth));
	}
}

int BottomInfo::fitNameLine(int availableWidth) {
	_nameLineWidth = availableWidth;
	fitDateText();
	return maxWidth();
}

int BottomInfo::countEffectMaxWidth() const {
	auto result = 0;
	if (_effect) {
		result += st::reactionInfoSize;
		result += st::reactionInfoBetween;
	}
	if (result) {
		result += (st::reactionInfoSkip - st::reactionInfoBetween);
	}
	return result;
}

int BottomInfo::countEffectHeight(int newWidth) const {
	const auto left = 0;
	auto x = 0;
	auto y = 0;
	auto widthLeft = newWidth;
	if (_effect) {
		const auto add = st::reactionInfoBetween;
		const auto width = st::reactionInfoSize;
		if (x > left && widthLeft < width) {
			x = left;
			y += st::msgDateFont->height;
			widthLeft = newWidth;
		}
		x += width + add;
		widthLeft -= width + add;
	}
	if (x > left) {
		y += st::msgDateFont->height;
	}
	return y;
}

int BottomInfo::firstLineWidth() const {
	if (height() == minHeight()) {
		return width();
	}
	return maxWidth() - _effectMaxWidth;
}

bool BottomInfo::isWide() const {
	return (_data.flags & Data::Flag::Edited)
		|| (_data.flags & Data::Flag::Deleted)
		|| _data.scheduleRepeatPeriod
		|| !_data.author.isEmpty()
		|| !_views.isEmpty()
		|| !_replies.isEmpty()
		|| _effect
		|| _data.tonStake;
}

TextState BottomInfo::textState(
		not_null<const Message*> view,
		QPoint position) const {
	const auto item = view->data();
	auto result = TextState(item);
	if (const auto link = replayEffectLink(view, position)) {
		result.link = link;
		return result;
	}
	const auto textWidth = _authorEditedDate.maxWidth();
	auto withTicksWidth = textWidth;
	if (_data.flags & (Data::Flag::OutLayout | Data::Flag::Sending)) {
		withTicksWidth += st::historySendStateSpace;
	}
	if (!_views.isEmpty()) {
		const auto viewsWidth = _views.maxWidth();
		const auto deletedWidth = (_data.flags & Data::Flag::Deleted)
			? DeletedBadgeWidth(PixelGram::CurrentConfig().antiDeleteMark, AntiDeleteTag())
			: 0;
		const auto right = width()
			- withTicksWidth
			- deletedWidth
			- ((_data.flags & Data::Flag::Pinned) ? st::historyPinWidth : 0)
			- st::historyViewsSpace
			- st::historyViewsWidth
			- viewsWidth;
		const auto inViews = QRect(
			right,
			0,
			withTicksWidth + st::historyViewsWidth,
			st::msgDateFont->height
		).contains(position);
		if (inViews) {
			result.customTooltip = true;
			const auto fullViews = tr::lng_views_tooltip(
				tr::now,
				lt_count_decimal,
				*_data.views);
			const auto fullForwards = _data.forwardsCount
				? ('\n' + tr::lng_forwards_tooltip(
					tr::now,
					lt_count_decimal,
					*_data.forwardsCount))
				: QString();
			result.customTooltipText = fullViews + fullForwards;
		}
	}
	const auto inTime = QRect(
		width() - withTicksWidth,
		0,
		withTicksWidth,
		st::msgDateFont->height
	).contains(position);
	if (inTime) {
		result.cursor = CursorState::Date;
	}
	return result;
}

ClickHandlerPtr BottomInfo::replayEffectLink(
		not_null<const Message*> view,
		QPoint position) const {
	if (!_effect) {
		return nullptr;
	}
	auto left = 0;
	auto top = 0;
	auto available = width();
	if (height() != minHeight()) {
		available = std::min(available, _effectMaxWidth);
		left += width() - available;
		top += st::msgDateFont->height;
	}
	if (_effect) {
		const auto image = QRect(
			left,
			top,
			st::reactionInfoSize,
			st::msgDateFont->height);
		if (image.contains(position)) {
			if (!_replayLink) {
				_replayLink = replayEffectLink(view);
			}
			return _replayLink;
		}
	}
	return nullptr;
}

ClickHandlerPtr BottomInfo::replayEffectLink(
		not_null<const Message*> view) const {
	const auto weak = base::make_weak(view);
	return std::make_shared<LambdaClickHandler>([=](ClickContext context) {
		const auto my = context.other.value<ClickHandlerContext>();
		if ([[maybe_unused]] const auto controller = my.sessionWindow.get()) {
			if (const auto strong = weak.get()) {
				strong->delegate()->elementStartEffect(strong, nullptr);
			}
		}
	});
}

bool BottomInfo::isSignedAuthorElided() const {
	return (_shownAuthor != _data.author);
}

int64 BottomInfo::shownMinute() const {
	return _data.shownMinute();
}

void BottomInfo::paint(
		QPainter &p,
		QPoint position,
		int outerWidth,
		bool unread,
		bool inverted,
		bool leftToRight,
		const PaintContext &context,
		bool external) const {
	const auto st = context.st;
	const auto stm = context.messageStyle();
	const auto &roles = PixelGram::CurrentM3Roles();
	// RTL mirrors icons around outer width; this one leaves an icon in place.
	const auto outer = [&](int left, const style::icon &icon) {
		return leftToRight ? (2 * left + icon.width()) : outerWidth;
	};

	auto right = position.x() + width();
	const auto firstLineBottom = position.y() + st::msgDateFont->height;
	if (_data.flags & Data::Flag::OutLayout) {
		const auto &icon = (_data.flags & Data::Flag::Sending)
			? (inverted
				? st->historySendingInvertedIcon()
				: st->historySendingIcon())
			: unread
			? (inverted
				? st->historySentInvertedIcon()
				: stm->historySentIcon)
			: (inverted
				? st->historyReceivedInvertedIcon()
				: stm->historyReceivedIcon);
		const auto iconX = right - icon.width();
		const auto iconY = position.y() + std::max(0, (st::msgDateFont->height - icon.height()) / 2);
		if (external) {
			icon.paint(
				p,
				QPoint(iconX, iconY),
				outer(iconX, icon),
				roles.primary);
		} else {
			icon.paint(
				p,
				QPoint(iconX, iconY),
				outer(iconX, icon));
		}
		right -= (icon.width() + style::ConvertScale(2));
	}

	const auto authorEditedWidth = _authorEditedDate.maxWidth();
	right -= authorEditedWidth;
	if (external) {
		p.setPen(roles.onSurfaceVariant);
	}
	_authorEditedDate.draw(
		p,
		{
			.position = style::rtlpoint(
				right,
				position.y(),
				outerWidth - authorEditedWidth),
			.availableWidth = authorEditedWidth,
			.palette = context.textPalette,
			.paused = context.paused,
		});

	if (_data.flags & Data::Flag::Deleted) {
		const auto mark = PixelGram::CurrentConfig().antiDeleteMark;
		if (mark != PixelGram::AntiDeleteMark::Hidden) {
			const auto customColor = PixelGram::CurrentConfig().antiDeleteMarkColor;
			const auto deletedColor = (customColor != 0)
				? QColor::fromRgba(customColor)
				: (external || !inverted)
				? roles.error
				: (roles.error.lightness() >= 150
					? roles.error
					: QColor(0xFF, 0xB4, 0xAB));
			const auto text = AntiDeleteTag();
			const auto totalDeletedWidth = DeletedBadgeWidth(mark, text);
			right -= totalDeletedWidth;

			p.save();
			PainterHighQualityEnabler hq(p);

			if (mark == PixelGram::AntiDeleteMark::Emoji
				|| (mark == PixelGram::AntiDeleteMark::Custom
					&& (text == u"🗑"_q || text == u"🗑️"_q))) {
				const auto iconSize = style::ConvertScale(11);
				const auto iconH = style::ConvertScale(11);
				const auto iconY = position.y() + (st::msgDateFont->height - iconH) / 2;
				PaintTrashIcon(p, right, iconY, iconSize, deletedColor);
			} else if (mark == PixelGram::AntiDeleteMark::Custom
				&& ContainsEmojiOrPictograph(text)) {
				if (customColor != 0) {
					PaintTintedEmojiText(p, right, position.y(), text, deletedColor);
				} else {
					p.setFont(st::msgDateFont);
					p.setPen(deletedColor);
					p.drawText(
						right,
						position.y() + st::msgDateFont->ascent,
						text);
				}
			} else {
				const auto iconSize = style::ConvertScale(10);
				const auto iconGap = style::ConvertScale(3);
				const auto iconX = right;
				const auto iconH = style::ConvertScale(11);
				const auto iconY = position.y() + (st::msgDateFont->height - iconH) / 2;
				PaintTrashIcon(p, iconX, iconY, iconSize, deletedColor);

				p.setFont(st::msgDateFont);
				p.setPen(deletedColor);
				p.drawText(
					iconX + iconSize + iconGap,
					position.y() + st::msgDateFont->ascent,
					text);
			}
			p.restore();
		}
	}

	if (_data.flags & Data::Flag::Silent) {
		const auto &icon = inverted
			? st->historySilentInvertedIcon()
			: stm->historySilentIcon;
		right -= st::historySilentWidth;
		icon.paint(
			p,
			right,
			firstLineBottom + st::historySilentTop,
			outer(right, icon));
	}
	if (_data.flags & Data::Flag::Ephemeral) {
		const auto &icon = inverted
			? st->historyEphemeralInvertedIcon()
			: stm->historyEphemeralIcon;
		right -= st::historyEphemeralStateWidth;
		icon.paint(
			p,
			right,
			firstLineBottom + st::historyEphemeralStateTop,
			outer(right, icon));
	}

	if (_data.flags & Data::Flag::Pinned) {
		const auto &icon = inverted
			? st->historyPinInvertedIcon()
			: stm->historyPinIcon;
		right -= st::historyPinWidth;
		const auto iconY = external
			? (position.y() + (st::msgDateFont->height - icon.height()) / 2)
			: (firstLineBottom + st::historyPinTop);
		icon.paint(
			p,
			right,
			iconY,
			outer(right, icon));
	}
	if (!_views.isEmpty()) {
		const auto viewsWidth = _views.maxWidth();
		right -= st::historyViewsSpace + viewsWidth;
		if (external) {
			p.setPen(roles.onSurfaceVariant);
		}
		_views.draw(
			p,
			{
				.position = style::rtlpoint(
					right,
					position.y(),
					outerWidth - viewsWidth),
				.availableWidth = viewsWidth,
				.palette = context.textPalette,
				.paused = context.paused,
			});

		const auto &icon = inverted
			? st->historyViewsInvertedIcon()
			: stm->historyViewsIcon;
		right -= st::historyViewsWidth;
		const auto iconY = external
			? (position.y() + (st::msgDateFont->height - icon.height()) / 2)
			: (firstLineBottom + st::historyViewsTop);
		if (external) {
			icon.paint(
				p,
				right,
				iconY,
				outer(right, icon),
				roles.onSurfaceVariant);
		} else {
			icon.paint(
				p,
				right,
				iconY,
				outer(right, icon));
		}
	}
	if (!_replies.isEmpty()) {
		const auto repliesWidth = _replies.maxWidth();
		right -= st::historyViewsSpace + repliesWidth;
		if (external) {
			p.setPen(roles.onSurfaceVariant);
		}
		_replies.draw(
			p,
			{
				.position = style::rtlpoint(
					right,
					position.y(),
					outerWidth - repliesWidth),
				.availableWidth = repliesWidth,
				.palette = context.textPalette,
				.paused = context.paused,
			});

		const auto &icon = inverted
			? st->historyRepliesInvertedIcon()
			: stm->historyRepliesIcon;
		right -= st::historyViewsWidth;
		const auto iconY = external
			? (position.y() + (st::msgDateFont->height - icon.height()) / 2)
			: (firstLineBottom + st::historyViewsTop);
		if (external) {
			icon.paint(
				p,
				right,
				iconY,
				outer(right, icon),
				roles.onSurfaceVariant);
		} else {
			icon.paint(
				p,
				right,
				iconY,
				outer(right, icon));
		}
	}
	if ((_data.flags & Data::Flag::Sending)
		&& !(_data.flags & Data::Flag::OutLayout)) {
		right -= st::historySendStateSpace;
		const auto &icon = inverted
			? st->historyViewsSendingInvertedIcon()
			: st->historyViewsSendingIcon();
		icon.paint(
			p,
			right,
			firstLineBottom + st::historyViewsTop,
			outer(right, icon));
	}
	if (_effect) {
		auto left = position.x();
		auto top = position.y();
		auto available = width();
		if (height() != minHeight()) {
			available = std::min(available, _effectMaxWidth);
			left += width() - available;
			top += st::msgDateFont->height;
		}
		paintEffect(p, position, left, top, available, context);
	}
}

void BottomInfo::paintEffect(
		QPainter &p,
		QPoint origin,
		int left,
		int top,
		int availableWidth,
		const PaintContext &context) const {
	struct SingleAnimation {
		not_null<Ui::ReactionFlyAnimation*> animation;
		QRect target;
	};
	std::vector<SingleAnimation> animations;

	auto x = left;
	auto y = top;
	auto widthLeft = availableWidth;
	if (_effect) {
		const auto animating = (_effect->animation != nullptr);
		const auto add = st::reactionInfoBetween;
		const auto width = st::reactionInfoSize;
		if (x > left && widthLeft < width) {
			x = left;
			y += st::msgDateFont->height;
			widthLeft = availableWidth;
		}
		if (_effect->image.isNull()) {
			_effect->image = _reactionsOwner->resolveEffectImageFor(
				_effect->id);
		}
		const auto image = QRect(
			x + (st::reactionInfoSize - st::effectInfoImage) / 2,
			y + (st::msgDateFont->height - st::effectInfoImage) / 2,
			st::effectInfoImage,
			st::effectInfoImage);
		if (!_effect->image.isNull()) {
			p.drawImage(image.topLeft(), _effect->image);
		}
		if (animating) {
			animations.push_back({
				.animation = _effect->animation.get(),
				.target = image,
			});
		}
		x += width + add;
		widthLeft -= width + add;
	}
	if (!animations.empty() && context.reactionInfo) {
		const auto now = context.now;
		context.reactionInfo->effectPaint = [
			now,
			origin,
			list = std::move(animations)
		](QPainter &p) {
			auto result = QRect();
			for (const auto &single : list) {
				const auto area = single.animation->paintGetArea(
					p,
					origin,
					single.target,
					QColor(255, 255, 255, 0), // Colored, for emoji status.
					QRect(), // Clip, for emoji status.
					now);
				result = result.isEmpty() ? area : result.united(area);
			}
			return result;
		};
	}
}

QSize BottomInfo::countCurrentSize(int newWidth) {
	if (newWidth >= maxWidth() || (_data.flags & Data::Flag::Shortcut)) {
		return optimalSize();
	}
	const auto dateHeight = (_data.flags & Data::Flag::Sponsored)
		? 0
		: st::msgDateFont->height;
	const auto noReactionsWidth = maxWidth() - _effectMaxWidth;
	accumulate_min(newWidth, std::max(noReactionsWidth, _effectMaxWidth));
	return QSize(
		newWidth,
		dateHeight + countEffectHeight(newWidth));
}

void BottomInfo::layout() {
	_compactDate = false;
	if (_data.flags & Data::Flag::NameLine) {
		_shownAuthorLimit = st::nameLineSignatureMaxWidth;
		_shownAuthor = ElideAuthor(_data.author, _shownAuthorLimit);
	}
	layoutDateText();
	layoutViewsText();
	layoutRepliesText();
	layoutEffectText();
	initDimensions();

	if (_data.flags & Data::Flag::NameLine) {
		const auto advance = [](const QString &text) {
			return st::msgDateFont->metrics().horizontalAdvance(text);
		};
		_fullWidth = maxWidth();
		_fullAuthorWidth = (_data.flags & Data::Flag::Imported)
			? 0
			: int(advance(_shownAuthor));
		_compactDateSaves = _data.showsLongDate()
			? int(advance(dateText(false)) - advance(dateText(true)))
			: 0;
		fitDateText();
	}
}

void BottomInfo::fitDateText() {
	if (!_nameLineWidth) {
		return;
	}
	const auto authorMaxWidth = st::nameLineSignatureMaxWidth;
	const auto useful = std::min(_fullAuthorWidth, authorMaxWidth / 2);
	const auto authorLeft = [&](bool compact) {
		const auto width = _fullWidth - (compact ? _compactDateSaves : 0);
		return _fullAuthorWidth - std::max(width - _nameLineWidth, 0);
	};
	const auto compact = (_compactDateSaves > 0)
		&& (authorLeft(false) < useful);
	const auto left = authorLeft(compact);
	const auto limit = (left == _fullAuthorWidth)
		? authorMaxWidth
		: (left < useful)
		? 0
		: left;
	const auto author = (_shownAuthorLimit == limit)
		? _shownAuthor
		: ElideAuthor(_data.author, limit);
	_shownAuthorLimit = limit;
	if (_compactDate != compact || _shownAuthor != author) {
		_compactDate = compact;
		_shownAuthor = author;
		layoutDateText();
		initDimensions();
	}
}

QString BottomInfo::dateText(bool compact) const {
	const auto editedPrimary = _data.showsEditedDate();
	if (editedPrimary && !compact) {
		return FormatEditedDate(_data.date, _data.editedDate);
	}
	const auto mark = (_data.flags & Data::Flag::Updated)
		? (tr::lng_ephemeral_updated(tr::now) + ' ')
		: (_data.flags & Data::Flag::Edited)
		? (tr::lng_edited(tr::now) + ' ')
		: (_data.flags & Data::Flag::EstimateDate)
		? (tr::lng_approximate(tr::now) + ' ')
		: _data.scheduleRepeatPeriod
		? (SchedulePeriodText(_data.scheduleRepeatPeriod) + ' ')
		: QString();
	const auto &shown = editedPrimary ? _data.editedDate : _data.date;
	return mark + ((_data.showsLongDate() && !compact)
		? Ui::FormatDateTimeSavedFrom(shown)
		: FormatMessageTime(shown.time()));
}

void BottomInfo::layoutDateText() {
	const auto author = _data.author;
	const auto prefix = !author.isEmpty() ? u", "_q : QString();
	const auto date = dateText(_compactDate);
	const auto afterAuthor = prefix + date;
	if (!(_data.flags & Data::Flag::NameLine)) {
		_shownAuthor = ElideAuthor(
			author,
			st::maxSignatureSize - st::msgDateFont->width(afterAuthor));
	}
	const auto name = _shownAuthor;
	const auto full = (_data.flags & Data::Flag::Sponsored)
		? QString()
		: (_data.flags & Data::Flag::Imported)
		? (date + ' ' + tr::lng_imported(tr::now))
		: name.isEmpty()
		? date
		: (name + afterAuthor);
	auto helper = Ui::Text::CustomEmojiHelper(
		Core::TextContext({ .session = &_reactionsOwner->session() }));
	auto marked = TextWithEntities();
	if (const auto count = _data.stars) {
		marked.append(
			Ui::Text::IconEmoji(&st::starIconEmojiSmall)
		).append(Lang::FormatCountToShort(count).string).append(u", "_q);
	}
	if (const auto stake = _data.tonStake) {
		marked.append(
			QString::number(stake / 1e9)
		).append(helper.image({
			.image = Ui::Emoji::SinglePixmap(
				Ui::Emoji::Find(QString::fromUtf8("\xf0\x9f\x92\x8e")),
				Ui::Emoji::GetSizeNormal()).toImage().scaledToHeight(
					st::stakeIconEmojiSize * style::DevicePixelRatio(),
					Qt::SmoothTransformation),
			.margin = QMargins(0, st::stakeIconEmojiTop, 0, 0),
			.textColor = false,
		})).append("  ");
	}
	marked.append(full);
	_authorEditedDate.setMarkedText(
		st::msgDateTextStyle,
		marked,
		Ui::NameTextOptions(),
		helper.context());
}

void BottomInfo::layoutViewsText() {
	if (!_data.views || (_data.flags & Data::Flag::Sending)) {
		_views.clear();
		return;
	}
	_views.setText(
		st::msgDateTextStyle,
		Lang::FormatCountToShort(std::max(*_data.views, 1)).string,
		Ui::NameTextOptions());
}

void BottomInfo::layoutRepliesText() {
	if (!_data.replies
		|| !*_data.replies
		|| (_data.flags & Data::Flag::RepliesContext)
		|| (_data.flags & Data::Flag::Sending)
		|| (_data.flags & Data::Flag::Shortcut)) {
		_replies.clear();
		return;
	}
	_replies.setText(
		st::msgDateTextStyle,
		Lang::FormatCountToShort(*_data.replies).string,
		Ui::NameTextOptions());
}

void BottomInfo::layoutEffectText() {
	if (!_data.effectId) {
		_effect = nullptr;
		return;
	}
	_effect = std::make_unique<Effect>(prepareEffectWithId(_data.effectId));
}

QSize BottomInfo::countOptimalSize() {
	if (_data.flags & Data::Flag::Shortcut) {
		return { st::historyShortcutStateSpace, st::msgDateFont->height };
	}
	auto width = 0;
	if (_data.flags & (Data::Flag::OutLayout | Data::Flag::Sending)) {
		width += st::historySendStateSpace;
	}
	width += _authorEditedDate.maxWidth();
	if (_data.flags & Data::Flag::Deleted) {
		width += DeletedBadgeWidth(PixelGram::CurrentConfig().antiDeleteMark, AntiDeleteTag());
	}
	if (!_views.isEmpty()) {
		width += st::historyViewsSpace
			+ _views.maxWidth()
			+ st::historyViewsWidth;
	}
	if (!_replies.isEmpty()) {
		width += st::historyViewsSpace
			+ _replies.maxWidth()
			+ st::historyViewsWidth;
	}
	if (_data.flags & Data::Flag::Pinned) {
		width += st::historyPinWidth;
	}
	if (_data.flags & Data::Flag::Silent) {
		width += st::historySilentWidth;
	}
	if (_data.flags & Data::Flag::Ephemeral) {
		width += st::historyEphemeralStateWidth;
	}
	_effectMaxWidth = countEffectMaxWidth();
	width += _effectMaxWidth;
	const auto dateHeight = (_data.flags & Data::Flag::Sponsored)
		? 0
		: st::msgDateFont->height;
	return QSize(width, dateHeight);
}

BottomInfo::Effect BottomInfo::prepareEffectWithId(EffectId id) {
	auto result = Effect{ .id = id };
	_reactionsOwner->preloadEffectImageFor(id);
	return result;
}

auto BottomInfo::takeEffectAnimation()
-> std::unique_ptr<Ui::ReactionFlyAnimation> {
	return _effect ? std::move(_effect->animation) : nullptr;
}

void BottomInfo::continueEffectAnimation(
		std::unique_ptr<Ui::ReactionFlyAnimation> animation) {
	if (_effect) {
		_effect->animation = std::move(animation);
	}
}

QRect BottomInfo::effectIconGeometry() const {
	if (!_effect) {
		return {};
	}
	auto left = 0;
	auto top = 0;
	auto available = width();
	if (height() != minHeight()) {
		available = std::min(available, _effectMaxWidth);
		left += width() - available;
		top += st::msgDateFont->height;
	}
	return QRect(
		left + (st::reactionInfoSize - st::effectInfoImage) / 2,
		top + (st::msgDateFont->height - st::effectInfoImage) / 2,
		st::effectInfoImage,
		st::effectInfoImage);
}

BottomInfo::Data BottomInfoDataFromMessage(not_null<Message*> message) {
	using Flag = BottomInfo::Data::Flag;
	const auto item = message->data();

	auto result = BottomInfo::Data();
	FillDates(result, message);
	result.effectId = item->effectId();
	if (message->hasOutLayout()) {
		result.flags |= Flag::OutLayout;
	}
	if (message->bubbleless()) {
		result.flags |= Flag::NameLine;
	}
	if (message->context() == Context::Replies) {
		result.flags |= Flag::RepliesContext;
	}
	if (item->isDeletedByAntiDelete()) {
		result.flags |= Flag::Deleted;
	}
	if (item->isSponsored()) {
		result.flags |= Flag::Sponsored;
	}
	if (item->isPinned() && message->context() != Context::Pinned) {
		result.flags |= Flag::Pinned;
	}
	if (message->context() == Context::ShortcutMessages) {
		result.flags |= Flag::Shortcut;
	} else if (message->context() == Context::MediaEditor) {
		result.flags |= Flag::FullDate;
	}
	if (!item->isPost()
		|| !item->hasRealFromId()
		|| !item->history()->peer->asChannel()->signatureProfiles()) {
		if (const auto msgsigned = item->Get<HistoryMessageSigned>()) {
			if (!msgsigned->isAnonymousRank) {
				result.author = msgsigned->author;
			}
		}
	}
	if (const auto views = item->Get<HistoryMessageViews>()) {
		if (views->views.count >= 0) {
			result.views = views->views.count;
		}
		if (views->replies.count >= 0 && !views->commentsMegagroupId) {
			result.replies = views->replies.count;
		}
		if (views->forwardsCount > 0) {
			result.forwardsCount = views->forwardsCount;
		}
	}
	if (item->isSending() || item->hasFailed()) {
		result.flags |= Flag::Sending;
	}
	if (item->isEphemeral()
		&& !message->hasBubble()
		&& (!message->media()
			|| !message->media()->drawsOwnEphemeralBadge())) {
		result.flags |= Flag::Ephemeral;
	}
	if (!item->history()->peer->isUser()) {
		const auto mine = PaidInformation{
			.messages = 1,
			.stars = item->starsPaid(),
		};
		const auto media = message->media();
		auto info = media ? media->paidInformation().value_or(mine) : mine;
		if (const auto total = info.stars) {
			result.stars = total;
		}
	}
	if (const auto media = item->media()) {
		if (const auto outcome = media->diceGameOutcome()) {
			result.tonStake = outcome.stakeNanoTon;
		}
	}
	const auto forwarded = item->Get<HistoryMessageForwarded>();
	if (forwarded && forwarded->imported) {
		result.flags |= Flag::Imported;
	}
	if (item->awaitingVideoProcessing()) {
		result.flags |= Flag::EstimateDate;
	}
	if (item->isScheduled()) {
		result.scheduleRepeatPeriod = item->scheduleRepeatPeriod();
		if (item->isSilent()) {
			result.flags |= Flag::Silent;
		}
	}
	// We don't want to pass and update it in Data for now.
	//if (item->unread()) {
	//	result.flags |= Flag::Unread;
	//}
	return result;
}

int64 BottomInfoMinuteFromView(not_null<const Element*> view) {
	auto data = BottomInfo::Data();
	FillDates(data, view);
	return data.shownMinute();
}

} // namespace HistoryView
