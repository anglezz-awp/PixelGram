/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "settings/sections/settings_main.h"
#include "settings/pixelgram_settings.h"
#include "settings/sections/settings_pixelgram.h"

#include "api/api_cloud_password.h"
#include "api/api_credits.h"
#include "api/api_global_privacy.h"
#include "api/api_peer_photo.h"
#include "api/api_premium.h"
#include "api/api_sensitive_content.h"
#include "apiwrap.h"
#include "base/platform/base_platform_info.h"
#include "base/call_delayed.h"
#include "boxes/keys_legend.h"
#include "boxes/language_box.h"
#include "boxes/star_gift_box.h"
#include "boxes/username_box.h"
#include "core/application.h"
#include "core/click_handler_types.h"
#include "data/components/credits.h"
#include "data/components/promo_suggestions.h"
#include "data/data_chat_filters.h"
#include "data/data_cloud_themes.h"
#include "data/data_session.h"
#include "data/data_user.h"
#include "info/profile/info_profile_badge.h"
#include "info/profile/info_profile_emoji_status_panel.h"
#include "info/profile/info_profile_phone_menu.h"
#include "info/profile/info_profile_values.h"
#include "info/stories/info_stories_widget.h"
#include "info/info_memento.h"
#include "lang/lang_cloud_manager.h"
#include "lang/lang_instance.h"
#include "lang/lang_keys.h"
#include "lottie/lottie_icon.h"
#include "main/main_account.h"
#include "main/main_app_config.h"
#include "main/main_domain.h"
#include "main/main_session.h"
#include "main/main_session_settings.h"
#include "menu/menu_checked_action.h"
#include "settings/cloud_password/settings_cloud_password_input.h"
#include "settings/sections/settings_advanced.h"
#include "settings/sections/settings_business.h"
#include "settings/sections/settings_calls.h"
#include "settings/sections/settings_chat.h"
#include "settings/sections/settings_credits.h"
#include "settings/sections/settings_folders.h"
#include "settings/sections/settings_gift_market.h"
#include "settings/sections/settings_information.h"
#include "settings/sections/settings_language.h"
#include "settings/sections/settings_notifications.h"
#include "settings/sections/settings_premium.h"
#include "settings/sections/settings_privacy_security.h"
#include "settings/settings_builder.h"
#include "settings/settings_codes.h"
#include "settings/settings_common_session.h"
#include "settings/settings_faq_suggestions.h"
#include "settings/settings_power_saving.h"
#include "settings/settings_scale_preview.h"
#include "settings/settings_sidebar.h"
#include "settings/settings_sidebar_button.h"
#include "storage/localstorage.h"
#include "ui/boxes/confirm_box.h"
#include "ui/boxes/peer_qr_box.h"
#include "ui/controls/userpic_button.h"
#include "ui/effects/ripple_animation.h"
#include "ui/layers/generic_box.h"
#include "ui/painter.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/text/format_values.h"
#include "ui/text/text_utilities.h"
#include "ui/toast/toast.h"
#include "ui/widgets/menu/menu_add_action_callback.h"
#include "ui/widgets/menu/menu_item_base.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/continuous_sliders.h"
#include "ui/widgets/popup_menu.h"
#include "ui/wrap/slide_wrap.h"
#include "ui/basic_click_handlers.h"
#include "ui/new_badges.h"
#include "ui/power_saving.h"
#include "ui/rect.h"
#include "ui/vertical_list.h"
#include "window/window_controller.h"
#include "window/window_session_controller.h"

#include <QtGui/QFontMetrics>
#include <QtGui/QPainterPath>

#include <cmath>

#include "styles/style_chat_helpers.h"
#include "styles/style_info.h"
#include "styles/style_layers.h"
#include "styles/style_menu_icons.h"
#include "styles/style_settings.h"

#include <QtGui/QClipboard>
#include <QtGui/QGuiApplication>
#include <QtGui/QWindow>

namespace Settings {
namespace {

using namespace Builder;

constexpr auto kSugValidatePhone = "VALIDATE_PHONE_NUMBER"_cs;

class Cover final : public Ui::FixedHeightWidget {
public:
	Cover(
		QWidget *parent,
		not_null<Window::SessionController*> controller,
		not_null<UserData*> user);
	~Cover();

	[[nodiscard]] not_null<Ui::UserpicButton*> userpic() const {
		return _userpic.data();
	}

private:
	void setupChildGeometry();
	void initViewers();
	void updatePhoneText();
	void refreshNameGeometry(int newWidth);
	void refreshPhoneGeometry(int newWidth);
	void refreshUsernameGeometry(int newWidth);
	void refreshQrButtonGeometry(int newWidth);

	const not_null<Window::SessionController*> _controller;
	const not_null<UserData*> _user;
	Info::Profile::EmojiStatusPanel _emojiStatusPanel;
	Info::Profile::Badge _badge;

	object_ptr<Ui::UserpicButton> _userpic;
	object_ptr<Ui::FlatLabel> _name = { nullptr };
	object_ptr<Ui::FlatLabel> _phone = { nullptr };
	QString _phoneText;
	object_ptr<Ui::FlatLabel> _username = { nullptr };
	object_ptr<Ui::IconButton> _qrButton = { nullptr };

};

Cover::Cover(
	QWidget *parent,
	not_null<Window::SessionController*> controller,
	not_null<UserData*> user)
: FixedHeightWidget(
	parent,
	st::settingsPhotoTop
		+ st::infoProfileCover.photo.size.height()
		+ st::settingsPhotoBottom)
, _controller(controller)
, _user(user)
, _badge(
	this,
	st::settingsCoverBadge,
	&user->session(),
	Info::Profile::BadgeContentForPeer(user),
	&_emojiStatusPanel,
	[=] {
		return controller->isGifPausedAtLeastFor(
			Window::GifPauseReason::Layer);
	},
	0, // customStatusLoopsLimit
	Info::Profile::BadgeType::Premium)
, _userpic(
	this,
	controller,
	_user,
	Ui::UserpicButton::Role::OpenPhoto,
	Ui::UserpicButton::Source::PeerPhoto,
	st::infoProfileCover.photo)
, _name(this, st::infoProfileCover.name)
, _phone(this, st::defaultFlatLabel, st::popupMenuWithIcons)
, _username(this, st::infoProfileMegagroupCover.status) {
	_user->updateFull();

	_name->setSelectable(true);
	_name->setContextCopyText(tr::lng_profile_copy_fullname(tr::now));

	_phone->setSelectable(true);
	_phone->setContextCopyText(tr::lng_profile_copy_phone(tr::now));
	const auto hook = [=](Ui::FlatLabel::ContextMenuRequest request) {
		if (request.selection.empty()) {
			const auto callback = [=] {
				Info::Profile::CopyPhoneToClipboard(
					Info::Profile::PhoneValue(_user));
			};
			request.menu->addAction(
				tr::lng_profile_copy_phone(tr::now),
				callback,
				&st::menuIconCopy);
		} else {
			_phone->fillContextMenu(request);
		}
		Info::Profile::AddPhoneSpoilerMenu(request.menu, _user);
	};
	_phone->setContextMenuHook(hook);

	initViewers();
	setupChildGeometry();

	_userpic->setVideoAllowed(true);
	_userpic->switchChangePhotoOverlay(_user->isSelf(), [=](
			Ui::UserpicButton::ChosenImage chosen) {
		auto &image = chosen.image;
		_userpic->showCustom(base::duplicate(image));
		const auto isMarkup = (chosen.markup.documentId != 0);
		_user->session().api().peerPhoto().upload(
			_user,
			{
				.image = std::move(image),
				.markupDocumentId = chosen.markup.documentId,
				.markupColors = chosen.markup.colors,
				.video = std::move(chosen.video),
			});
		if (!isMarkup) {
			_userpic->showUploadProgress();
		}
	});

	_badge.setPremiumClickCallback([=] {
		_emojiStatusPanel.show(
			_controller,
			_badge.widget(),
			_badge.sizeTag());
	});
	_badge.updated() | rpl::on_next([=] {
		refreshNameGeometry(width());
	}, _name->lifetime());

	_qrButton.create(this, st::infoProfileLabeledButtonQr);
	_qrButton->setAccessibleName(tr::lng_group_invite_context_qr(tr::now));
	_qrButton->setClickedCallback([=, show = controller->uiShow()] {
		Ui::DefaultShowFillPeerQrBoxCallback(show, _user);
	});
	_qrButton->show();
	refreshNameGeometry(width());
	refreshQrButtonGeometry(width());
}

Cover::~Cover() = default;

void Cover::setupChildGeometry() {
	using namespace rpl::mappers;
	widthValue(
	) | rpl::on_next([=](int newWidth) {
		_userpic->moveToLeft(
			st::settingsPhotoLeft,
			st::settingsPhotoTop,
			newWidth);
		refreshNameGeometry(newWidth);
		refreshPhoneGeometry(newWidth);
		refreshUsernameGeometry(newWidth);
		refreshQrButtonGeometry(newWidth);
	}, lifetime());
}

void Cover::initViewers() {
	Info::Profile::NameValue(
		_user
	) | rpl::on_next([=](const QString &name) {
		_name->setText(name);
		refreshNameGeometry(width());
	}, lifetime());

	Info::Profile::PhoneValue(
		_user
	) | rpl::on_next([=](const TextWithEntities &value) {
		_phoneText = value.text;
		updatePhoneText();
	}, lifetime());

	_user->session().settings().phoneNumberHiddenValue(
	) | rpl::on_next([=] {
		updatePhoneText();
	}, lifetime());

	Info::Profile::UsernameValue(
		_user
	) | rpl::on_next([=](const TextWithEntities &value) {
		_username->setMarkedText(tr::link(value.text.isEmpty()
			? tr::lng_settings_username_add(tr::now)
			: value.text));
		refreshUsernameGeometry(width());
	}, lifetime());

	_username->overrideLinkClickHandler([=] {
		if (_controller->showFrozenError()) {
			return;
		}
		const auto username = _user->username();
		if (username.isEmpty()) {
			_controller->show(Box(UsernamesBox, _user));
		} else {
			QGuiApplication::clipboard()->setText(
				_user->session().createInternalLinkFull(username));
			_controller->showToast({
				.text = { tr::lng_username_copied(tr::now) },
				.iconLottie = u"toast/voip_invite"_q,
				.iconLottieSize = st::toastLottieIconSize,
			});
		}
	});
}

void Cover::refreshNameGeometry(int newWidth) {
	const auto nameLeft = st::settingsNameLeft;
	const auto nameTop = st::settingsNameTop;
	const auto qrButtonWidth = (_qrButton && !_qrButton->isHidden())
		? (_qrButton->width() + st::infoProfileCover.rightSkip)
		: 0;
	auto nameWidth = newWidth
		- nameLeft
		- st::infoProfileCover.rightSkip
		- qrButtonWidth;
	if (const auto width = _badge.widget() ? _badge.widget()->width() : 0) {
		nameWidth -= st::infoVerifiedCheckPosition.x() + width;
	}
	_name->resizeToNaturalWidth(nameWidth);
	_name->moveToLeft(nameLeft, nameTop, newWidth);
	const auto badgeLeft = nameLeft + _name->width();
	const auto badgeTop = nameTop;
	const auto badgeBottom = nameTop + _name->height();
	_badge.move(badgeLeft, badgeTop, badgeBottom);
}

void Cover::updatePhoneText() {
	if (_user->session().settings().phoneNumberHidden()) {
		_phone->setMarkedText(
			Ui::Text::Wrapped({ _phoneText }, EntityType::Spoiler));
	} else {
		_phone->setText(_phoneText);
	}
	refreshPhoneGeometry(width());
}

void Cover::refreshPhoneGeometry(int newWidth) {
	const auto phoneLeft = st::settingsPhoneLeft;
	const auto phoneTop = st::settingsPhoneTop;
	const auto phoneWidth = newWidth
		- phoneLeft
		- st::infoProfileCover.rightSkip;
	_phone->resizeToWidth(phoneWidth);
	_phone->moveToLeft(phoneLeft, phoneTop, newWidth);
}

void Cover::refreshUsernameGeometry(int newWidth) {
	const auto usernameLeft = st::settingsUsernameLeft;
	const auto usernameTop = st::settingsUsernameTop;
	const auto usernameRight = st::infoProfileCover.rightSkip;
	const auto usernameWidth = newWidth - usernameLeft - usernameRight;
	_username->resizeToWidth(usernameWidth);
	_username->moveToLeft(usernameLeft, usernameTop, newWidth);
}

void Cover::refreshQrButtonGeometry(int newWidth) {
	if (!_qrButton) {
		return;
	}
	const auto buttonTop = (height() - _qrButton->height()) / 2;
	const auto buttonRight = st::infoProfileCover.rightSkip;
	const auto inset = st::infoProfileLabeledButtonQrInset;
	_qrButton->moveToRight(buttonRight - inset, buttonTop, newWidth);
}

void BuildSectionButtons(SectionBuilder &builder) {
	const auto session = builder.session();
	const auto controller = builder.controller();
	const auto showOther = builder.showOther();
	const auto classic = PixelGram::CurrentConfig().classicTelegramSettings;

	// Group 1: Profile & Account
	if (!session->supportMode()) {
		builder.addButton({
			.title = tr::lng_settings_my_account(),
			.description = classic ? QString() : PixelGram::Tr(
				u"Профиль, номер телефона, имя пользователя, био"_q,
				u"Profile, phone number, username, bio"_q),
			.groupPosition = Ui::GroupPosition::Single,
			.targetSection = InformationId(),
			.icon = { &st::menuIconProfile },
			.onClick = [=] {
				controller->showSection(
					Info::Stories::MakeMyProfile(session->user()));
			},
			.keywords = { u"profile"_q, u"edit"_q, u"information"_q },
		});
		if (!classic) {
			builder.addSkip(14);
		}
	}

	// Group 2: PixelGram Mods
	builder.addSectionButton({
		.title = rpl::single(PixelGram::Tr(u"Настройки PixelGram"_q, u"PixelGram Settings"_q)),
		.description = classic ? QString() : PixelGram::Tr(
			u"Ghost Mode, внешний вид, чаты, другое"_q,
			u"Ghost Mode, appearance, chats, tools"_q),
		.groupPosition = Ui::GroupPosition::Single,
		.targetSection = PixelGramId(),
		.icon = { &st::menuIconTune },
		.keywords = { u"pixelgram"_q, u"ghost"_q, u"anti-delete"_q, u"bypass"_q },
	});
	if (!classic) {
		builder.addSkip(14);
	}

	// Group 3: Communication & Privacy
	builder.addSectionButton({
		.title = tr::lng_settings_section_notify(),
		.description = classic ? QString() : PixelGram::Tr(
			u"Личные сообщения, группы, каналы, звуки"_q,
			u"Private chats, groups, channels, sounds"_q),
		.groupPosition = Ui::GroupPosition::First,
		.targetSection = NotificationsId(),
		.icon = { &st::menuIconNotifications },
		.keywords = { u"alerts"_q, u"sounds"_q, u"badge"_q },
	});

	builder.addSectionButton({
		.title = tr::lng_settings_section_privacy(),
		.description = classic ? QString() : PixelGram::Tr(
			u"Код-пароль, двухэтапная аутентификация, черный список"_q,
			u"Passcode, two-step verification, blocked users"_q),
		.groupPosition = Ui::GroupPosition::Middle,
		.targetSection = PrivacySecurityId(),
		.icon = { &st::menuIconLock },
		.keywords = { u"security"_q, u"passcode"_q, u"password"_q, u"2fa"_q },
	});

	builder.addSectionButton({
		.title = tr::lng_settings_section_chat_settings(),
		.description = classic ? QString() : PixelGram::Tr(
			u"Темы, обои, стикеры, эмодзи, пузыри сообщений"_q,
			u"Themes, wallpapers, stickers, emoji, message bubbles"_q),
		.groupPosition = Ui::GroupPosition::Middle,
		.targetSection = ChatId(),
		.icon = { &st::menuIconChatBubble },
		.keywords = { u"themes"_q, u"appearance"_q, u"stickers"_q },
	});

	{ // Folders
		const auto preload = [=] {
			session->data().chatsFilters().requestSuggested();
		};
		const auto hasFilters = session->data().chatsFilters().has()
			|| session->settings().dialogsFiltersEnabled();

		auto shownProducer = hasFilters
			? rpl::single(true) | rpl::type_erased
			: (rpl::single(rpl::empty) | rpl::then(
				session->appConfig().refreshed()
			) | rpl::map([=] {
			const auto enabled = session->appConfig().get<bool>(
				u"dialog_filters_enabled"_q,
				false);
			if (enabled) {
				preload();
			}
			return enabled;
		}));

		if (hasFilters) {
			preload();
		}

		builder.addButton({
			.title = tr::lng_settings_section_filters(),
			.description = classic ? QString() : PixelGram::Tr(
				u"Вкладки, фильтры и сортировка диалогов"_q,
				u"Tabs, filters, and chat sorting"_q),
			.groupPosition = Ui::GroupPosition::Last,
			.targetSection = FoldersId(),
			.icon = { &st::menuIconShowInFolder },
			.onClick = [=] { showOther(FoldersId()); },
			.keywords = { u"filters"_q, u"tabs"_q },
			.shown = std::move(shownProducer),
		});
		if (!classic) {
			builder.addSkip(14);
		}
	}

	builder.addSectionButton({
		.title = tr::lng_settings_advanced(),
		.targetSection = AdvancedId(),
		.icon = { &st::menuIconManage },
		.keywords = { u"performance"_q, u"proxy"_q, u"experimental"_q },
	});

	builder.addSectionButton({
		.title = tr::lng_settings_section_devices(),
		.targetSection = CallsId(),
		.icon = { &st::menuIconUnmute },
		.keywords = { u"sessions"_q, u"calls"_q },
	});

	builder.addButton({
		.id = u"main/power"_q,
		.title = tr::lng_settings_power_menu(),
		.targetSection = PowerSavingId(),
		.icon = { &st::menuIconPowerUsage },
		.keywords = { u"battery"_q, u"animations"_q, u"power"_q, u"saving"_q },
	});

	builder.addButton({
		.id = u"main/language"_q,
		.title = tr::lng_settings_language(),
		.targetSection = LanguageSectionId(),
		.icon = { &st::menuIconTranslate },
		.label = rpl::single(
			Lang::GetInstance().id()
		) | rpl::then(
			Lang::GetInstance().idChanges()
		) | rpl::map([] { return Lang::GetInstance().nativeName(); }),
		.keywords = { u"translate"_q, u"localization"_q, u"language"_q },
	});
}

void BuildInterfaceScale(SectionBuilder &builder) {
	if (!HasInterfaceScale()) {
		return;
	}

	builder.addDivider();

	builder.add(
		[](const WidgetContext &ctx) {
			const auto window = &ctx.controller->window();
			auto wrap = object_ptr<Ui::VerticalLayout>(ctx.container);
			if (ctx.selection) {
				PaintSidebarCard(wrap.data());
				const auto top = st::settingsSidebarCardInset
					- st::settingsSidebarVertical;
				Ui::AddSkip(wrap.data(), top);
			}
			SetupInterfaceScale(
				window,
				wrap.data(),
				true,
				ctx.selection != nullptr);
			if (ctx.selection) {
				Ui::AddSkip(wrap.data());
			}
			return SectionBuilder::WidgetToAdd{ .widget = std::move(wrap) };
		},
		[] {
			return SearchEntry{
				.id = u"main/scale"_q,
				.title = tr::lng_settings_default_scale(tr::now),
				.keywords = { u"zoom"_q, u"size"_q, u"interface"_q, u"ui"_q },
			};
		});

	builder.addSkip();
}

void BuildPremiumSection(SectionBuilder &builder) {
	const auto session = builder.session();
	const auto controller = builder.controller();
	const auto showOther = builder.showOther();

	if (!session->premiumPossible()) {
		return;
	}

	builder.addDivider();

	builder.addPremiumButton({
		.id = u"main/premium"_q,
		.title = tr::lng_premium_summary_title(),
		.targetSection = PremiumId(),
		.onClick = [=] {
			controller->setPremiumRef("settings");
			showOther(PremiumId());
		},
		.keywords = { u"subscription"_q },
	});

	session->credits().load();
	builder.addPremiumButton({
		.id = u"main/credits"_q,
		.title = tr::lng_settings_credits(),
		.targetSection = CreditsId(),
		.label = session->credits().balanceValue(
		) | rpl::map([](CreditsAmount c) {
			return c
				? Lang::FormatCreditsAmountToShort(c).string
				: QString();
		}),
		.credits = true,
		.onClick = [=] {
			controller->setPremiumRef("settings");
			showOther(CreditsId());
		},
		.keywords = { u"stars"_q, u"balance"_q },
	});

	session->credits().tonLoad();
	builder.addButton({
		.id = u"main/currency"_q,
		.title = tr::lng_settings_currency(),
		.targetSection = CurrencyId(),
		.icon = { &st::menuIconTon },
		.label = session->credits().tonBalanceValue(
		) | rpl::map([](CreditsAmount c) {
			return c ? Lang::FormatCreditsAmountToShort(c).string : u""_q;
		}),
		.onClick = [=] {
			controller->setPremiumRef("settings");
			showOther(CurrencyId());
		},
		.keywords = { u"ton"_q, u"crypto"_q, u"wallet"_q },
		.shown = session->credits().tonBalanceValue(
		) | rpl::map([](CreditsAmount c) { return !c.empty(); }),
	});

	builder.addButton({
		.id = u"main/business"_q,
		.title = tr::lng_business_title(),
		.targetSection = BusinessId(),
		.icon = { .icon = &st::menuIconEarn },
		.onClick = [=] { showOther(BusinessId()); },
		.keywords = { u"work"_q, u"company"_q },
	});

	const auto marketEnabled = session->appConfig().get<bool>(
		u"stargifts_merged_resale_enabled"_q,
		true);
	if (marketEnabled) {
		const auto market = builder.addButton({
			.id = u"main/gift-market"_q,
			.title = tr::lng_settings_gift_market(),
			.targetSection = GiftMarketId(),
			.icon = { .icon = &st::menuIconShop },
			.onClick = [=] { showOther(GiftMarketId()); },
			.keywords = { u"collectibles"_q, u"resale"_q, u"buy"_q },
		});
		if (market) {
			Ui::NewBadge::AddAfterButtonText(
				market,
				tr::lng_settings_gift_market(),
				st::settingsButton,
				QDate(2026, 12, 11));
		}
	}

	if (session->premiumCanBuy()) {
		builder.addButton({
			.id = u"main/send-gift"_q,
			.title = tr::lng_settings_gift_premium(),
			.icon = { .icon = &st::menuIconGiftPremium },
			.onClick = [=] { Ui::ChooseStarGiftRecipient(controller); },
			.keywords = { u"present"_q, u"send"_q },
		});
	}

	builder.addSkip();
}

class CircleRippleIconButton final : public Ui::IconButton {
public:
	using Ui::IconButton::IconButton;

protected:
	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::EllipseMask(size());
	}
};

void BuildHelpSection(SectionBuilder &builder, bool sidebar = false) {
	builder.addDivider();

	const auto controller = builder.controller();
	const auto faq = builder.addButton({
		.id = u"main/faq"_q,
		.title = tr::lng_settings_faq(),
		.icon = { &st::menuIconFaq },
		.onClick = [=] { OpenFaq(controller); },
		.keywords = {
			u"help"_q,
			u"support"_q,
			u"questions"_q,
			u"shortcuts"_q,
			u"keyboard"_q,
			u"hotkeys"_q,
			u"legend"_q,
			u"gestures"_q,
		},
	});
	if (faq) {
		const auto &style = sidebar
			? st::settingsSidebarKeysLegend
			: st::settingsFaqKeysLegend;
		const auto legend = Ui::CreateChild<CircleRippleIconButton>(
			faq,
			style);
		legend->setAccessibleName(tr::lng_keys_legend_title(tr::now));
		faq->sizeValue(
		) | rpl::on_next([=, &style](const QSize &size) {
			const auto right = st::settingsButtonRightSkip
				- st::settingsFaqKeysLegend.iconPosition.x()
				+ (st::settingsFaqKeysLegend.width - style.width) / 2;
			legend->moveToRight(
				right,
				(size.height() - legend->height()) / 2);
		}, legend->lifetime());
		legend->setClickedCallback([=] {
			ShowKeysLegend(&controller->window());
		});
	}

	builder.addButton({
		.id = u"main/features"_q,
		.title = tr::lng_settings_features(),
		.icon = { &st::menuIconEmojiObjects },
		.onClick = [=] { OpenFeatures(controller); },
		.keywords = { u"tips"_q, u"tutorial"_q },
	});

	builder.addButton({
		.id = u"main/ask-question"_q,
		.title = tr::lng_settings_ask_question(),
		.icon = { &st::menuIconDiscussion },
		.onClick = [=] { OpenAskQuestionConfirm(controller); },
		.keywords = { u"contact"_q, u"feedback"_q },
	});

	builder.addSkip();
}

auto AddValidationCard(
		not_null<Ui::VerticalLayout*> container,
		bool sidebar) {
	const auto gap = sidebar
		? st::settingsSidebarCardSkip - st::settingsSidebarVertical
		: 0;
	const auto wrap = container->add(
		object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
			container,
			object_ptr<Ui::VerticalLayout>(container),
			QMargins(0, 0, 0, gap)));
	if (sidebar) {
		PaintSidebarCard(wrap->entity());
	}
	return wrap;
}

not_null<Ui::FlatLabel*> AddValidationText(
		not_null<Ui::VerticalLayout*> content,
		bool sidebar,
		rpl::producer<QString> title,
		rpl::producer<TextWithEntities> about) {
	if (sidebar) {
		content->add(
			object_ptr<Ui::FlatLabel>(
				content,
				std::move(title),
				st::settingsSuggestionTitle),
			st::settingsSuggestionTitlePadding,
			style::al_top);
	} else {
		Ui::AddSubsectionTitle(
			content,
			std::move(title),
			QMargins(
				st::boxRowPadding.left()
					- st::defaultSubsectionTitlePadding.left(),
				0,
				0,
				0));
	}
	const auto label = content->add(
		object_ptr<Ui::FlatLabel>(
			content,
			std::move(about),
			sidebar ? st::settingsSuggestionAbout : st::boxLabel),
		sidebar ? st::settingsSuggestionAboutPadding : st::boxRowPadding,
		sidebar ? style::al_top : style::al_left);
	if (sidebar) {
		label->setTryMakeSimilarLines(true);
	}
	return label;
}

auto AddValidationButtons(
		not_null<Ui::VerticalLayout*> content,
		bool sidebar) {
	if (!sidebar) {
		Ui::AddSkip(content);
		Ui::AddSkip(content);
	}
	return content->add(
		object_ptr<Ui::FixedHeightWidget>(
			content,
			st::inviteLinkButton.height),
		sidebar
			? st::settingsSuggestionButtonsPadding
			: st::inviteLinkButtonsPadding);
}

void BuildValidationSuggestions(SectionBuilder &builder) {
	for (const auto setup : {
			SetupValidatePhoneNumberSuggestion,
			SetupValidatePasswordSuggestion }) {
		builder.add([=](const WidgetContext &ctx) {
			auto wrap = object_ptr<Ui::VerticalLayout>(ctx.container);
			setup(
				ctx.controller,
				wrap.data(),
				ctx.showOther,
				ctx.selection != nullptr);
			return SectionBuilder::WidgetToAdd{ .widget = std::move(wrap) };
		});
	}
}

// Material 3 settings design helpers.

[[nodiscard]] QColor M3Alpha(QColor color, int alpha) {
	color.setAlpha(alpha);
	return color;
}

[[nodiscard]] QColor M3ContrastInk(const QColor &background) {
	const auto luminance = 0.299 * background.red()
		+ 0.587 * background.green()
		+ 0.114 * background.blue();
	return (luminance > 150.)
		? QColor(0, 0, 0)
		: QColor(255, 255, 255);
}

[[nodiscard]] QFont M3Font(int px, bool semibold) {
	auto font = semibold ? st::semiboldFont->f : st::normalFont->f;
	font.setPixelSize(std::max(style::ConvertScale(px), 1));
	return font;
}

enum class M3AccentKind {
	Primary,
	Secondary,
	Tertiary,
	Error,
};

struct M3AccentColors {
	QColor container;
	QColor ink;
};

[[nodiscard]] QColor M3PageBg() {
	const auto &roles = PixelGram::CurrentM3Roles();
	return roles.surface;
}

[[nodiscard]] QColor M3CardBg(bool hovered = false) {
	const auto &roles = PixelGram::CurrentM3Roles();
	auto base = roles.surfaceContainer;
	if (std::abs(base.lightness() - roles.surface.lightness()) < 6) {
		base = Ui::BlendColors(roles.surface, roles.onSurface, 0.06);
	}
	if (hovered) {
		return Ui::BlendColors(base, roles.onSurface, 0.07);
	}
	return base;
}

[[nodiscard]] QColor M3CardBorder() {
	const auto &roles = PixelGram::CurrentM3Roles();
	return M3Alpha(roles.outlineVariant, 70);
}

[[nodiscard]] M3AccentColors M3AccentFor(M3AccentKind kind) {
	const auto &roles = PixelGram::CurrentM3Roles();
	const auto surface = M3CardBg();
	switch (kind) {
	case M3AccentKind::Primary:
		return {
			Ui::BlendColors(surface, roles.primaryContainer, 0.85),
			roles.onPrimaryContainer,
		};
	case M3AccentKind::Secondary:
		return {
			Ui::BlendColors(surface, roles.secondaryContainer, 0.85),
			roles.onSecondaryContainer,
		};
	case M3AccentKind::Tertiary:
		return {
			Ui::BlendColors(surface, roles.tertiaryContainer, 0.85),
			roles.onTertiaryContainer,
		};
	case M3AccentKind::Error:
		return {
			Ui::BlendColors(surface, roles.errorContainer, 0.78),
			roles.onErrorContainer,
		};
	}
	return { roles.primaryContainer, roles.onPrimaryContainer };
}

void PaintIconFit(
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

void PaintScallopedBadge(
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
		// Smooth M3 Expressive 4-sided soft pillow/clover (matches Android)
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

class M3CardRow final : public Ui::RippleButton {
public:
	M3CardRow(
		QWidget *parent,
		const style::icon &icon,
		QString title,
		QString subtitle,
		const QColor &badgeBg,
		const QColor &badgeFg,
		int lobes = 12)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _icon(&icon)
	, _title(std::move(title))
	, _subtitle(std::move(subtitle))
	, _badgeBg(badgeBg)
	, _badgeFg(badgeFg)
	, _lobes(lobes) {
		resize(
			100,
			style::ConvertScale(_subtitle.isEmpty() ? 54 : 68));
		setCursor(style::cur_pointer);
		setAccessibleName(_title);
	}

	void setRightLabel(const QString &label) {
		if (_rightLabel != label) {
			_rightLabel = label;
			update();
		}
	}

	void setInGroup(bool inGroup, bool first = false, bool last = false) {
		_inGroup = inGroup;
		_firstInGroup = first;
		_lastInGroup = last;
		update();
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = PixelGram::CurrentM3Roles();
		const auto radius = style::ConvertScale(22);

		if (!_inGroup) {
			p.setPen(QPen(M3CardBorder(), 1.));
			p.setBrush(M3CardBg(isOver() && isEnabled()));
			p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);
		} else if (isOver() && isEnabled()) {
			const auto inset = style::ConvertScale(6);
			p.setPen(Qt::NoPen);
			p.setBrush(M3Alpha(roles.onSurface, 18));
			p.drawRoundedRect(
				rect().adjusted(inset, 1, -inset, -1),
				style::ConvertScale(16),
				style::ConvertScale(16));
		}

		auto ripple = M3Alpha(roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);

		const auto pad = style::ConvertScale(16);
		const auto badgeSize = style::ConvertScale(40);
		const auto badgeRect = QRect(
			pad,
			(height() - badgeSize) / 2,
			badgeSize,
			badgeSize);
		if (_lobes > 0) {
			PaintScallopedBadge(p, badgeRect, _badgeBg, _lobes);
		} else {
			p.setPen(Qt::NoPen);
			p.setBrush(_badgeBg);
			p.drawEllipse(badgeRect);
		}
		const auto iconSize = style::ConvertScale(20);
		const auto iconRect = QRect(
			badgeRect.center().x() - iconSize / 2,
			badgeRect.center().y() - iconSize / 2,
			iconSize,
			iconSize);
		PaintIconFit(p, *_icon, iconRect, _badgeFg);

		const auto gap = style::ConvertScale(14);
		const auto rightPad = style::ConvertScale(18);
		const auto left = pad + badgeSize + gap;
		auto right = width() - rightPad;
		if (!_rightLabel.isEmpty()) {
			const auto labelFont = M3Font(13, true);
			const auto labelWidth = QFontMetrics(labelFont)
				.horizontalAdvance(_rightLabel);
			p.setFont(labelFont);
			p.setPen(roles.onSurfaceVariant);
			p.drawText(
				QRect(right - labelWidth, 0, labelWidth, height()),
				Qt::AlignRight | Qt::AlignVCenter,
				_rightLabel);
			right -= labelWidth + gap;
		}
		const auto available = std::max(right - left, 10);
		const auto titleFont = M3Font(15, true);
		const auto titleFm = QFontMetrics(titleFont);
		if (_subtitle.isEmpty()) {
			p.setFont(titleFont);
			p.setPen(roles.onSurface);
			p.drawText(
				QRect(left, 0, available, height()),
				Qt::AlignLeft | Qt::AlignVCenter,
				titleFm.elidedText(_title, Qt::ElideRight, available));
		} else {
			const auto subFont = M3Font(12, false);
			const auto subFm = QFontMetrics(subFont);
			const auto titleH = titleFm.height();
			const auto subH = subFm.height();
			const auto lineGap = style::ConvertScale(2);
			const auto total = titleH + lineGap + subH;
			const auto top = (height() - total) / 2;
			p.setFont(titleFont);
			p.setPen(roles.onSurface);
			p.drawText(
				QRect(left, top, available, titleH),
				Qt::AlignLeft | Qt::AlignVCenter,
				titleFm.elidedText(_title, Qt::ElideRight, available));
			p.setFont(subFont);
			p.setPen(roles.onSurfaceVariant);
			p.drawText(
				QRect(left, top + titleH + lineGap, available, subH),
				Qt::AlignLeft | Qt::AlignVCenter,
				subFm.elidedText(_subtitle, Qt::ElideRight, available));
		}
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(
			size(),
			style::ConvertScale(_inGroup ? 16 : 22));
	}

private:
	const style::icon *_icon = nullptr;
	QString _title;
	QString _subtitle;
	QString _rightLabel;
	QColor _badgeBg;
	QColor _badgeFg;
	int _lobes = 12;
	bool _inGroup = false;
	bool _firstInGroup = false;
	bool _lastInGroup = false;
};

class M3GroupCard final : public Ui::VerticalLayout {
public:
	M3GroupCard(QWidget *parent, QString header)
	: VerticalLayout(parent)
	, _header(std::move(header)) {
		if (!_header.isEmpty()) {
			const auto headerWidget = add(object_ptr<Ui::RpWidget>(this));
			headerWidget->resize(100, style::ConvertScale(34));
			headerWidget->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(headerWidget);
				const auto &roles = PixelGram::CurrentM3Roles();
				p.setFont(M3Font(13, true));
				p.setPen(roles.onSurfaceVariant);
				const auto left = style::ConvertScale(18);
				p.drawText(
					QRect(left, style::ConvertScale(8), headerWidget->width() - 2 * left, headerWidget->height() - style::ConvertScale(8)),
					Qt::AlignLeft | Qt::AlignVCenter,
					_header);
			}, headerWidget->lifetime());
		}
	}

	M3CardRow *addGroupRow(
			const style::icon &icon,
			QString title,
			QString subtitle,
			M3AccentKind accent,
			Fn<void()> onClick,
			int lobes = 12) {
		const auto colors = M3AccentFor(accent);
		const auto row = add(
			object_ptr<M3CardRow>(
				this,
				icon,
				std::move(title),
				std::move(subtitle),
				colors.container,
				colors.ink,
				lobes));
		row->setInGroup(true);
		row->setClickedCallback(std::move(onClick));
		return row;
	}

	void finishGroup() {
		const auto pad = add(object_ptr<Ui::RpWidget>(this));
		pad->resize(100, style::ConvertScale(8));
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto radius = style::ConvertScale(22);
		p.setPen(QPen(M3CardBorder(), 1.));
		p.setBrush(M3CardBg());
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);
	}

private:
	QString _header;
};

class M3GridTile final : public Ui::RippleButton {
public:
	M3GridTile(
		QWidget *parent,
		const style::icon &icon,
		QString title,
		QString subtitle,
		const QColor &badgeBg,
		const QColor &badgeFg,
		int lobes)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _icon(&icon)
	, _title(std::move(title))
	, _subtitle(std::move(subtitle))
	, _badgeBg(badgeBg)
	, _badgeFg(badgeFg)
	, _lobes(lobes) {
		setCursor(style::cur_pointer);
		setAccessibleName(_title);
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = PixelGram::CurrentM3Roles();
		const auto radius = style::ConvertScale(22);
		p.setPen(QPen(M3CardBorder(), 1.));
		p.setBrush(M3CardBg(isOver() && isEnabled()));
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);
		auto ripple = M3Alpha(roles.onSurface, 26);
		paintRipple(p, 0, 0, &ripple);

		const auto pad = style::ConvertScale(14);
		const auto top = style::ConvertScale(14);
		const auto badgeSize = style::ConvertScale(42);
		const auto badgeRect = QRect(pad, top, badgeSize, badgeSize);
		PaintScallopedBadge(p, badgeRect, _badgeBg, _lobes);
		const auto iconSize = style::ConvertScale(20);
		const auto iconRect = QRect(
			badgeRect.center().x() - iconSize / 2,
			badgeRect.center().y() - iconSize / 2,
			iconSize,
			iconSize);
		PaintIconFit(p, *_icon, iconRect, _badgeFg);

		const auto available = std::max(width() - 2 * pad, 10);
		const auto titleFont = M3Font(15, true);
		const auto subFont = M3Font(12, false);
		const auto titleFm = QFontMetrics(titleFont);
		const auto titleTop = top + badgeSize + style::ConvertScale(10);
		const auto titleH = titleFm.height();
		p.setFont(titleFont);
		p.setPen(roles.onSurface);
		p.drawText(
			QRect(pad, titleTop, available, titleH),
			Qt::AlignLeft | Qt::AlignVCenter,
			titleFm.elidedText(_title, Qt::ElideRight, available));
		const auto subTop = titleTop + titleH + style::ConvertScale(2);
		const auto subHeight = std::max(
			height() - subTop - style::ConvertScale(10),
			0);
		if (subHeight > 0) {
			p.setFont(subFont);
			p.setPen(roles.onSurfaceVariant);
			const auto subRect = QRect(pad, subTop, available, subHeight);
			p.setClipRect(subRect);
			p.drawText(
				subRect,
				Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap,
				_subtitle);
		}
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(
			size(),
			style::ConvertScale(22));
	}

private:
	const style::icon *_icon = nullptr;
	QString _title;
	QString _subtitle;
	QColor _badgeBg;
	QColor _badgeFg;
	int _lobes = 8;
};

class M3QuickGrid final : public Ui::RpWidget {
public:
	M3QuickGrid(
		QWidget *parent,
		const style::icon &leftIcon,
		QString leftTitle,
		QString leftSubtitle,
		Fn<void()> leftClick,
		const style::icon &rightIcon,
		QString rightTitle,
		QString rightSubtitle,
		Fn<void()> rightClick)
	: RpWidget(parent) {
		const auto &roles = PixelGram::CurrentM3Roles();
		const auto leftAccent = M3AccentFor(M3AccentKind::Primary);
		const auto rightAccent = M3AccentFor(M3AccentKind::Tertiary);
		const auto leftBadge = Ui::BlendColors(
			roles.surfaceContainer,
			leftAccent.container,
			0.72);
		const auto rightBadge = Ui::BlendColors(
			roles.surfaceContainer,
			rightAccent.container,
			0.72);
		_tiles[0] = Ui::CreateChild<M3GridTile>(
			this,
			leftIcon,
			std::move(leftTitle),
			std::move(leftSubtitle),
			leftBadge,
			leftAccent.ink,
			12);
		_tiles[1] = Ui::CreateChild<M3GridTile>(
			this,
			rightIcon,
			std::move(rightTitle),
			std::move(rightSubtitle),
			rightBadge,
			rightAccent.ink,
			4);
		_tiles[0]->setClickedCallback(std::move(leftClick));
		_tiles[1]->setClickedCallback(std::move(rightClick));
		_tiles[0]->show();
		_tiles[1]->show();
		resize(100, style::ConvertScale(132));
		sizeValue() | rpl::on_next([=](QSize size) {
			const auto gap = style::ConvertScale(8);
			const auto w = std::max((size.width() - gap) / 2, 1);
			const auto h = size.height();
			_tiles[0]->setGeometry(0, 0, w, h);
			_tiles[1]->setGeometry(w + gap, 0, size.width() - w - gap, h);
		}, lifetime());
	}

private:
	M3GridTile *_tiles[2] = {};
};

class M3PillButton final : public Ui::RippleButton {
public:
	M3PillButton(
		QWidget *parent,
		QString text,
		const style::icon *icon = nullptr)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _text(std::move(text))
	, _icon(icon) {
		resize(100, style::ConvertScale(36));
		setCursor(style::cur_pointer);
		if (!_text.isEmpty()) {
			setAccessibleName(_text);
		}
	}

	void setText(const QString &text) {
		if (_text != text) {
			_text = text;
			update();
		}
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = PixelGram::CurrentM3Roles();
		const auto radius = height() / 2;
		auto fill = Ui::BlendColors(
			roles.primaryContainer,
			roles.primary,
			0.42);
		if (isOver() && isEnabled()) {
			fill = Ui::BlendColors(fill, roles.primary, 0.12);
		}
		p.setPen(Qt::NoPen);
		p.setBrush(fill);
		p.drawRoundedRect(rect(), radius, radius);
		const auto ink = M3ContrastInk(fill);
		auto ripple = M3Alpha(ink, 50);
		paintRipple(p, 0, 0, &ripple);
		if (_icon) {
			const auto iconSize = style::ConvertScale(20);
			const auto iconRect = QRect(
				(width() - iconSize) / 2,
				(height() - iconSize) / 2,
				iconSize,
				iconSize);
			PaintIconFit(p, *_icon, iconRect, ink);
		} else {
			const auto font = M3Font(15, true);
			p.setFont(font);
			p.setPen(ink);
			const auto fm = QFontMetrics(font);
			const auto text = fm.elidedText(
				_text,
				Qt::ElideRight,
				std::max(width() - style::ConvertScale(28), 10));
			p.drawText(rect(), Qt::AlignCenter, text);
		}
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::RoundRectMask(size(), height() / 2);
	}

private:
	QString _text;
	const style::icon *_icon = nullptr;
};

class M3CircleIconButton final : public Ui::RippleButton {
public:
	M3CircleIconButton(QWidget *parent, const style::icon &icon, int size)
	: RippleButton(parent, st::defaultRippleAnimation)
	, _icon(&icon) {
		resize(size, size);
		setCursor(style::cur_pointer);
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = PixelGram::CurrentM3Roles();
		p.setPen(Qt::NoPen);
		p.setBrush(roles.primary);
		p.drawEllipse(rect());
		auto ripple = M3Alpha(roles.onPrimary, 60);
		paintRipple(p, 0, 0, &ripple);
		const auto inset = style::ConvertScale(8);
		PaintIconFit(
			p,
			*_icon,
			rect().marginsRemoved(QMargins(inset, inset, inset, inset)),
			roles.onPrimary);
	}

	QImage prepareRippleMask() const override {
		return Ui::RippleAnimation::EllipseMask(size());
	}

private:
	const style::icon *_icon = nullptr;
};

class M3HeroCard final : public Ui::RpWidget {
public:
	M3HeroCard(
		QWidget *parent,
		not_null<Window::SessionController*> controller,
		not_null<UserData*> user)
	: RpWidget(parent)
	, _controller(controller)
	, _user(user)
	, _pad(style::ConvertScale(14))
	, _btnHeight(style::ConvertScale(36)) {
		const auto avatarH = st::infoProfileCover.photo.size.height();
		const auto minContentH = style::ConvertScale(92);
		resize(100, _pad + std::max(avatarH, minContentH) + _pad);

		_user->updateFull();

		_userpic = Ui::CreateChild<Ui::UserpicButton>(
			this,
			controller,
			_user,
			Ui::UserpicButton::Role::OpenPhoto,
			Ui::UserpicButton::Source::PeerPhoto,
			st::infoProfileCover.photo);
		_userpic->setVideoAllowed(true);
		_userpic->switchChangePhotoOverlay(_user->isSelf(), [=](
				Ui::UserpicButton::ChosenImage chosen) {
			auto &image = chosen.image;
			_userpic->showCustom(base::duplicate(image));
			const auto isMarkup = (chosen.markup.documentId != 0);
			_user->session().api().peerPhoto().upload(
				_user,
				{
					.image = std::move(image),
					.markupDocumentId = chosen.markup.documentId,
					.markupColors = chosen.markup.colors,
					.video = std::move(chosen.video),
				});
			if (!isMarkup) {
				_userpic->showUploadProgress();
			}
		});
		_userpic->show();

		const auto badgeSize = style::ConvertScale(28);
		_badge = Ui::CreateChild<M3CircleIconButton>(
			this,
			st::menuIconPhoto,
			badgeSize);
		_badge->setClickedCallback([=] {
			(void)_userpic->showChangePhotoMenu();
		});
		_badge->show();

		_accounts = Ui::CreateChild<M3PillButton>(this, QString());
		_accounts->show();
		_edit = Ui::CreateChild<M3PillButton>(
			this,
			QString(),
			&st::menuIconEdit);
		_edit->show();

		_menu = lifetime().make_state<base::unique_qptr<Ui::PopupMenu>>();

		_edit->setClickedCallback([=] {
			_controller->showSection(
				Info::Stories::MakeMyProfile(_user));
		});
		_accounts->setClickedCallback([=] {
			showAccountsMenu();
		});

		Info::Profile::NameValue(
			_user
		) | rpl::on_next([=](const QString &name) {
			_name = name;
			update();
		}, lifetime());
		Info::Profile::PhoneValue(
			_user
		) | rpl::on_next([=](const TextWithEntities &value) {
			_phone = value.text;
			update();
		}, lifetime());
		Info::Profile::UsernameValue(
			_user
		) | rpl::on_next([=](const TextWithEntities &value) {
			_username = value.text;
			update();
		}, lifetime());
		_user->session().settings().phoneNumberHiddenValue(
		) | rpl::on_next([=] {
			update();
		}, lifetime());
		Core::App().domain().accountsChanges(
		) | rpl::on_next([=] {
			updateAccountsLabel();
		}, lifetime());

		updateAccountsLabel();
		sizeValue() | rpl::on_next([=](QSize) {
			layoutChildren();
		}, lifetime());
		layoutChildren();
	}

	[[nodiscard]] not_null<Ui::UserpicButton*> userpic() const {
		return _userpic;
	}

protected:
	void paintEvent(QPaintEvent *e) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = PixelGram::CurrentM3Roles();
		const auto radius = style::ConvertScale(24);
		const auto cardBg = Ui::BlendColors(
			M3CardBg(),
			roles.primaryContainer,
			0.75);
		p.setPen(QPen(M3CardBorder(), 1.));
		p.setBrush(cardBg);
		p.drawRoundedRect(rect().adjusted(0, 0, -1, -1), radius, radius);

		const auto avatar = st::infoProfileCover.photo.size;
		const auto textLeft = _pad + avatar.width() + style::ConvertScale(14);
		const auto available = std::max(width() - textLeft - _pad, 10);
		const auto nameTop = _pad + style::ConvertScale(2);
		const auto nameFont = M3Font(16, true);
		p.setFont(nameFont);
		p.setPen(roles.onPrimaryContainer);
		p.drawText(
			QRect(textLeft, nameTop, available, style::ConvertScale(22)),
			Qt::AlignLeft | Qt::AlignVCenter,
			QFontMetrics(nameFont).elidedText(
				_name,
				Qt::ElideRight,
				available));

		auto sub = QString();
		if (!_phone.isEmpty()
			&& !_user->session().settings().phoneNumberHidden()) {
			sub = _phone;
		}
		if (!_username.isEmpty()) {
			if (!sub.isEmpty()) {
				sub += u" \u2022 "_q;
			}
			sub += _username;
		}
		if (!sub.isEmpty()) {
			const auto subTop = nameTop + style::ConvertScale(22);
			const auto subFont = M3Font(12, false);
			p.setFont(subFont);
			p.setPen(M3Alpha(roles.onPrimaryContainer, 0xCC));
			p.drawText(
				QRect(textLeft, subTop, available, style::ConvertScale(16)),
				Qt::AlignLeft | Qt::AlignVCenter,
				QFontMetrics(subFont).elidedText(
					sub,
					Qt::ElideRight,
					available));
		}
	}

private:
	void layoutChildren() {
		const auto w = width();
		const auto h = height();
		const auto avatar = st::infoProfileCover.photo.size;
		const auto avatarTop = (h - avatar.height()) / 2;
		_userpic->moveToLeft(_pad, avatarTop, w);
		const auto badgeSize = style::ConvertScale(28);
		_badge->moveToLeft(
			_pad + avatar.width() - badgeSize + style::ConvertScale(4),
			avatarTop + avatar.height() - badgeSize + style::ConvertScale(4),
			w);
		const auto textLeft = _pad + avatar.width() + style::ConvertScale(14);
		const auto pillsTop = h - _pad - _btnHeight;
		const auto editSize = _btnHeight;
		const auto editLeft = std::max(w - _pad - editSize, textLeft);
		_edit->setGeometry(editLeft, pillsTop, editSize, editSize);
		const auto accountsWidth = std::max(
			editLeft - textLeft - style::ConvertScale(8),
			style::ConvertScale(64));
		_accounts->setGeometry(textLeft, pillsTop, accountsWidth, editSize);
	}

	void updateAccountsLabel() {
		auto count = 0;
		for (const auto &account : Core::App().domain().orderedAccounts()) {
			if (account->sessionExists()) {
				++count;
			}
		}
		_accounts->setText(
			PixelGram::Tr(u"Аккаунты (%1)"_q, u"Accounts (%1)"_q).arg(count));
	}

	void showAccountsMenu() {
		*_menu = base::make_unique_q<Ui::PopupMenu>(
			_accounts,
			st::popupMenuWithIcons);
		auto &domain = Core::App().domain();
		const auto accounts = domain.orderedAccounts();
		for (const auto &account : accounts) {
			if (!account->sessionExists()) {
				continue;
			}
			const auto user = account->session().user();
			const auto current = (user == _user);
			auto text = user->name();
			if (text.isEmpty()) {
				text = tr::lng_settings_my_account(tr::now);
			}
			if (current) {
				text += PixelGram::Tr(u" (текущий)"_q, u" (current)"_q);
			}
			(*_menu)->addAction(text, [=] {
				if (!current) {
					Core::App().domain().maybeActivate(account);
				}
			});
		}
		if (int(accounts.size()) < domain.maxAccounts()) {
			(*_menu)->addSeparator();
			(*_menu)->addAction(
				tr::lng_menu_add_account(tr::now),
				[=] {
					Core::App().setActivePrimaryWindow(
						&_controller->window());
					Core::App().domain().addActivated(
						MTP::Environment{});
				},
				&st::menuIconAddAccount);
		}
		(*_menu)->popup(_accounts->mapToGlobal(
			QPoint(0, _accounts->height() + style::ConvertScale(4))));
	}

	const not_null<Window::SessionController*> _controller;
	const not_null<UserData*> _user;
	const int _pad;
	const int _btnHeight;
	Ui::UserpicButton *_userpic = nullptr;
	M3PillButton *_accounts = nullptr;
	M3PillButton *_edit = nullptr;
	M3CircleIconButton *_badge = nullptr;
	base::unique_qptr<Ui::PopupMenu> *_menu = nullptr;
	QString _name;
	QString _phone;
	QString _username;
};

class Main final : public Section<Main> {
public:
	Main(
		QWidget *parent,
		not_null<Window::SessionController*> controller,
		const rpl::variable<Type> *selection = nullptr);

	[[nodiscard]] rpl::producer<QString> title() override;

	void fillTopBarMenu(const Ui::Menu::MenuCallback &addAction) override;
	void showFinished() override;

protected:
	void keyPressEvent(QKeyEvent *e) override;

private:
	void setupContent(const rpl::variable<Type> *selection);
	void setupMaterialContent(
		not_null<Ui::VerticalLayout*> content,
		bool inSidebar);

	QPointer<Ui::UserpicButton> _userpic;

};

Main::Main(
	QWidget *parent,
	not_null<Window::SessionController*> controller,
	const rpl::variable<Type> *selection)
: Section(parent, controller) {
	setupContent(selection);
}

rpl::producer<QString> Main::title() {
	return tr::lng_menu_settings();
}

void Main::fillTopBarMenu(const Ui::Menu::MenuCallback &addAction) {
	const auto &list = Core::App().domain().accounts();
	if (list.size() < Core::App().domain().maxAccounts()) {
		addAction(tr::lng_menu_add_account(tr::now), [=] {
			Core::App().setActivePrimaryWindow(&controller()->window());
			Core::App().domain().addActivated(MTP::Environment{});
		}, &st::menuIconAddAccount);
	}
	if (!controller()->session().supportMode()) {
		addAction(
			tr::lng_settings_information(tr::now),
			[=] { showOther(InformationId()); },
			&st::menuIconEdit);
	}
	const auto window = &controller()->window();
	const auto logout = addAction({
		.text = tr::lng_settings_logout(tr::now),
		.handler = [=] { window->showLogoutOptions(); },
		.icon = &st::menuIconLeaveAttention,
		.isAttention = true,
	});
	logout->setProperty("highlight-control-id", u"settings/log-out"_q);
}

void Main::keyPressEvent(QKeyEvent *e) {
	crl::on_main(this, [=, text = e->text()]{
		CodesFeedString(controller(), text);
	});
	return Section::keyPressEvent(e);
}

void Main::setupContent(const rpl::variable<Type> *selection) {
	const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);

	const auto window = controller();
	const auto session = &window->session();
	if (PixelGram::CurrentConfig().classicTelegramSettings) {
		content->paintRequest() | rpl::on_next([=] {
			auto p = QPainter(content);
			p.fillRect(content->rect(), st::boxBg);
		}, content->lifetime());

		const auto cover = content->add(object_ptr<Cover>(
			content,
			window,
			session->user()));
		_userpic = cover->userpic();

		const SectionBuildMethod buildMethod = [=](
				not_null<Ui::VerticalLayout*> container,
				not_null<Window::SessionController*> controller,
				Fn<void(Type)> showOther,
				rpl::producer<> showFinished) {
			auto &lifetime = container->lifetime();
			const auto highlights = lifetime.make_state<HighlightRegistry>();
			const auto isPaused = Window::PausedIn(
				controller,
				Window::GifPauseReason::Layer);
			auto builder = SectionBuilder(WidgetContext{
				.container = container,
				.controller = controller,
				.showOther = std::move(showOther),
				.isPaused = isPaused,
				.highlights = highlights,
				.selection = selection,
			});
			builder.addDivider();
			builder.addSkip();
			BuildValidationSuggestions(builder);
			BuildSectionButtons(builder);
			builder.addSkip();
			BuildInterfaceScale(builder);
			BuildPremiumSection(builder);
			BuildHelpSection(builder, selection != nullptr);

			std::move(showFinished) | rpl::on_next([=] {
				for (const auto &[id, entry] : *highlights) {
					if (entry.widget) {
						controller->checkHighlightControl(
							id,
							entry.widget,
							base::duplicate(entry.args));
					}
				}
			}, lifetime);
		};
		build(content, buildMethod);
	} else {
		setupMaterialContent(content, selection != nullptr);
	}

	Ui::ResizeFitChild(this, content);

	session->api().cloudPassword().reload();
	session->api().reloadContactSignupSilent();
	session->api().sensitiveContent().reload();
	session->api().globalPrivacy().reload();
	session->api().premium().reload();
	session->data().cloudThemes().refresh();
	session->faqSuggestions().request();
}

void Main::setupMaterialContent(
		not_null<Ui::VerticalLayout*> content,
		bool inSidebar) {
	const auto controller = this->controller();
	const auto session = &controller->session();
	const auto user = session->user();
	const auto showOther = showOtherMethod();

	content->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(content);
		p.fillRect(content->rect(), M3PageBg());
	}, content->lifetime());

	const auto margin = [](int top, int bottom) {
		return style::margins(
			style::ConvertScale(12),
			style::ConvertScale(top),
			style::ConvertScale(12),
			style::ConvertScale(bottom));
	};
	const auto addSkip = [&](int height) {
		Ui::AddSkip(content, style::ConvertScale(height));
	};
	const auto addStandaloneRow = [&](
			const style::icon &icon,
			QString title,
			QString subtitle,
			M3AccentKind accent,
			Fn<void()> onClick,
			int lobes = 12) {
		const auto colors = M3AccentFor(accent);
		const auto row = content->add(
			object_ptr<M3CardRow>(
				content,
				icon,
				std::move(title),
				std::move(subtitle),
				colors.container,
				colors.ink,
				lobes),
			margin(4, 4));
		row->setClickedCallback(std::move(onClick));
		return row;
	};

	const auto hero = content->add(
		object_ptr<M3HeroCard>(content, controller, user),
		margin(8, 6));
	_userpic = hero->userpic();

	const auto hubRow = addStandaloneRow(
		st::menuIconTune,
		u"PixelGram"_q,
		PixelGram::Tr(u"Настройки мода"_q, u"Mod settings"_q),
		M3AccentKind::Primary,
		[=] { showOther(PixelGramId()); },
		12);
	hubRow->setRightLabel(PixelGram::Tr(u"Открыть"_q, u"Open"_q));

	const auto ghostActive = PixelGram::CurrentConfig().activeGhostCount();
	const auto ghostSub = (ghostActive > 0)
		? PixelGram::Tr(u"Активно: %1/5 функций невидимки"_q, u"Active: %1/5 ghost options"_q).arg(ghostActive)
		: PixelGram::Tr(u"Скрытие чтения, онлайна и набора"_q, u"Hide read, online & typing"_q);
	content->add(
		object_ptr<M3QuickGrid>(
			content,
			st::menuIconPalette,
			PixelGram::Tr(u"Темы и вид"_q, u"Themes & UI"_q),
			PixelGram::Tr(u"Цвета, формы аватаров и стиль"_q, u"Colors, avatar shapes & style"_q),
			[=] { showOther(PixelGramAppearanceId()); },
			st::menuIconStealth,
			PixelGram::Tr(u"Призрак"_q, u"Ghost"_q),
			ghostSub,
			[=] { showOther(PixelGramGhostId()); }),
		margin(4, 4));

	const auto spyCount = PixelGram::GetSpyArchiveCount();
	const auto spySub = (spyCount > 0)
		? PixelGram::Tr(u"Архив удалённых (%1) и история"_q, u"Deleted archive (%1) & history"_q).arg(spyCount)
		: PixelGram::Tr(u"Архив и история сообщений"_q, u"Deleted archive & edit history"_q);
	addStandaloneRow(
		st::menuIconLock,
		PixelGram::Tr(u"Шпион"_q, u"Spy"_q),
		spySub,
		M3AccentKind::Primary,
		[=] { showOther(PixelGramSpyId()); },
		12);

	SetupValidatePhoneNumberSuggestion(controller, content, showOther);
	SetupValidatePasswordSuggestion(controller, content, showOther);

	// Grouped "General" card matching Android Material 3 design
	const auto mainGroup = content->add(
		object_ptr<M3GroupCard>(content, PixelGram::Tr(u"Основные"_q, u"General"_q)),
		margin(6, 4));

	if (!session->supportMode()) {
		mainGroup->addGroupRow(
			st::menuIconProfile,
			tr::lng_settings_my_account(tr::now),
			PixelGram::Tr(u"Профиль, номер телефона, имя пользователя, био"_q, u"Profile, phone number, username, bio"_q),
			M3AccentKind::Primary,
			[=] {
				controller->showSection(
					Info::Stories::MakeMyProfile(session->user()));
			});
	}
	mainGroup->addGroupRow(
		st::menuIconChatBubble,
		tr::lng_settings_section_chat_settings(tr::now),
		PixelGram::Tr(u"Темы, обои, стикеры, эмодзи, пузыри сообщений"_q, u"Themes, wallpapers, stickers, emoji, bubbles"_q),
		M3AccentKind::Primary,
		[=] { showOther(ChatId()); });
	mainGroup->addGroupRow(
		st::menuIconLock,
		tr::lng_settings_section_privacy(tr::now),
		PixelGram::Tr(u"Код-пароль, двухэтапная аутентификация, черный список"_q, u"Passcode, two-step verification, blocked users"_q),
		M3AccentKind::Primary,
		[=] { showOther(PrivacySecurityId()); });
	mainGroup->addGroupRow(
		st::menuIconNotifications,
		tr::lng_settings_section_notify(tr::now),
		PixelGram::Tr(u"Личные сообщения, группы, каналы, звуки"_q, u"Private chats, groups, channels, sounds"_q),
		M3AccentKind::Primary,
		[=] { showOther(NotificationsId()); });
	mainGroup->addGroupRow(
		st::menuIconStorage,
		tr::lng_settings_advanced(tr::now),
		PixelGram::Tr(u"Данные и память, прокси и эксперименты"_q, u"Data and storage, proxy & experimental"_q),
		M3AccentKind::Primary,
		[=] { showOther(AdvancedId()); });
	mainGroup->addGroupRow(
		st::menuIconShowInFolder,
		tr::lng_settings_section_filters(tr::now),
		PixelGram::Tr(u"Вкладки, фильтры и сортировка диалогов"_q, u"Tabs, filters, and chat sorting"_q),
		M3AccentKind::Primary,
		[=] {
			session->data().chatsFilters().requestSuggested();
			showOther(FoldersId());
		});
	mainGroup->addGroupRow(
		st::menuIconDevices,
		tr::lng_settings_section_devices(tr::now),
		PixelGram::Tr(u"Активные сеансы и звонки"_q, u"Active sessions, speakers & camera"_q),
		M3AccentKind::Primary,
		[=] { showOther(CallsId()); });
	mainGroup->addGroupRow(
		st::menuIconPowerUsage,
		tr::lng_settings_power_menu(tr::now),
		PixelGram::Tr(u"Энергосбережение и анимации"_q, u"Power saving and animations"_q),
		M3AccentKind::Primary,
		[=] {
			controller->show(Box(PowerSavingBox, PowerSaving::Flags()));
		});

	const auto langRow = mainGroup->addGroupRow(
		st::menuIconTranslate,
		tr::lng_settings_language(tr::now),
		PixelGram::Tr(u"Язык интерфейса"_q, u"Interface language"_q),
		M3AccentKind::Primary,
		[=] {
			LanguageBox::Show(controller);
		});
	langRow->setRightLabel(Lang::GetInstance().nativeName());
	(rpl::single(Lang::GetInstance().id())
		| rpl::then(Lang::GetInstance().idChanges())
		| rpl::map([] { return Lang::GetInstance().nativeName(); })
		) | rpl::on_next([langRow](QString name) {
			langRow->setRightLabel(name);
		}, langRow->lifetime());
	mainGroup->finishGroup();

	if (HasInterfaceScale()) {
		addSkip(4);
		SetupInterfaceScale(&controller->window(), content, false);
	}

	if (session->premiumPossible()) {
		const auto premiumGroup = content->add(
			object_ptr<M3GroupCard>(content, u"Premium"_q),
			margin(6, 4));
		premiumGroup->addGroupRow(
			st::menuIconPremium,
			tr::lng_premium_summary_title(tr::now),
			PixelGram::Tr(u"Эксклюзивные функции и повышенные лимиты"_q, u"Exclusive features and doubled limits"_q),
			M3AccentKind::Primary,
			[=] {
				controller->setPremiumRef("settings");
				showOther(PremiumId());
			});

		session->credits().load();
		const auto creditsRow = premiumGroup->addGroupRow(
			st::menuIconStar,
			tr::lng_settings_credits(tr::now),
			PixelGram::Tr(u"Баланс Telegram Stars"_q, u"Telegram Stars balance"_q),
			M3AccentKind::Tertiary,
			[=] {
				controller->setPremiumRef("settings");
				showOther(CreditsId());
			});
		session->credits().balanceValue()
			| rpl::map([](CreditsAmount c) {
				return c
					? Lang::FormatCreditsAmountToShort(c).string
					: QString();
			})
			| rpl::on_next([creditsRow](QString value) {
				creditsRow->setRightLabel(value);
			}, creditsRow->lifetime());

		session->credits().tonLoad();
		const auto currencyWrap = premiumGroup->add(
			object_ptr<Ui::SlideWrap<Ui::VerticalLayout>>(
				premiumGroup,
				object_ptr<Ui::VerticalLayout>(premiumGroup)));
		const auto currencyAccent = M3AccentFor(M3AccentKind::Primary);
		const auto currencyRow = currencyWrap->entity()->add(
			object_ptr<M3CardRow>(
				currencyWrap->entity(),
				st::menuIconTon,
				tr::lng_settings_currency(tr::now),
				PixelGram::Tr(u"Криптовалюта TON"_q, u"TON cryptocurrency"_q),
				currencyAccent.container,
				currencyAccent.ink,
				12));
		currencyRow->setInGroup(true);
		currencyRow->setClickedCallback([=] {
			controller->setPremiumRef("settings");
			showOther(CurrencyId());
		});
		session->credits().tonBalanceValue()
			| rpl::map([](CreditsAmount c) {
				return c
					? Lang::FormatCreditsAmountToShort(c).string
					: u""_q;
			})
			| rpl::on_next([currencyRow](QString value) {
				currencyRow->setRightLabel(value);
			}, currencyRow->lifetime());
		currencyWrap->toggleOn(
			session->credits().tonBalanceValue()
				| rpl::map([](CreditsAmount c) { return !c.empty(); }));
		currencyWrap->finishAnimating();

		premiumGroup->addGroupRow(
			st::menuIconShop,
			tr::lng_business_title(tr::now),
			PixelGram::Tr(u"Инструменты для бизнеса"_q, u"Business tools"_q),
			M3AccentKind::Secondary,
			[=] { showOther(BusinessId()); });

		if (session->premiumCanBuy()) {
			premiumGroup->addGroupRow(
				st::menuIconGiftPremium,
				tr::lng_settings_gift_premium(tr::now),
				PixelGram::Tr(u"Отправить подарок другу"_q, u"Send a gift to a friend"_q),
				M3AccentKind::Tertiary,
				[=] { Ui::ChooseStarGiftRecipient(controller); });
		}
		premiumGroup->finishGroup();
	}

	const auto helpGroup = content->add(
		object_ptr<M3GroupCard>(content, PixelGram::Tr(u"Помощь"_q, u"Help"_q)),
		margin(6, 4));
	helpGroup->addGroupRow(
		st::menuIconFaq,
		tr::lng_settings_faq(tr::now),
		PixelGram::Tr(u"Частые вопросы и подсказки"_q, u"Frequently asked questions"_q),
		M3AccentKind::Secondary,
		[=] { OpenFaq(base::make_weak(controller)); });
	helpGroup->addGroupRow(
		st::menuIconEmojiObjects,
		tr::lng_settings_features(tr::now),
		PixelGram::Tr(u"Советы и возможности Telegram"_q, u"Tips and Telegram features"_q),
		M3AccentKind::Secondary,
		[=] { OpenFeatures(base::make_weak(controller)); });
	helpGroup->addGroupRow(
		st::menuIconDiscussion,
		tr::lng_settings_ask_question(tr::now),
		PixelGram::Tr(u"Задать вопрос команде поддержки"_q, u"Ask the support team a question"_q),
		M3AccentKind::Secondary,
		[=] { OpenAskQuestionConfirm(controller); });
	helpGroup->finishGroup();

	addSkip(18);
}

void Main::showFinished() {
	if (const auto userpic = _userpic.data()) {
		controller()->checkHighlightControl(u"profile-photo"_q, userpic, {
			.margin = st::settingsPhotoHighlightMargin,
			.shape = HighlightShape::Ellipse,
		});
		const auto emojiId = u"profile-photo/use-emoji"_q;
		if (controller()->takeHighlightControlId(emojiId)) {
			if (const auto popupMenu = userpic->showChangePhotoMenu()) {
				const auto menu = popupMenu->menu();
				for (const auto &action : menu->items()) {
					const auto controlId = "highlight-control-id";
					if (action->property(controlId).toString() == emojiId) {
						HighlightWidget(action.get());
						break;
					}
				}
			}
		}
	}
	Section<Main>::showFinished();
}

const auto kMeta = BuildHelper({
	.id = Main::Id(),
	.parentId = nullptr,
	.title = &tr::lng_menu_settings,
	.icon = &st::menuIconSettings,
}, [](SectionBuilder &builder) {
	builder.addDivider();

	builder.add(nullptr, [] {
		return SearchEntry{
			.id = u"main/profile-photo"_q,
			.title = tr::lng_profile_set_photo_for(tr::now),
			.keywords = { u"photo"_q, u"avatar"_q, u"picture"_q, u"profile"_q },
			.icon = { &st::menuIconProfile },
			.deeplink = u"tg://settings/profile-photo"_q,
		};
	});

	BuildValidationSuggestions(builder);
	BuildSectionButtons(builder);

	builder.addSkip();

	BuildInterfaceScale(builder);
	BuildPremiumSection(builder);
	BuildHelpSection(builder);
});

} // namespace

void SetupLanguageButton(
		not_null<Window::Controller*> window,
		not_null<Ui::VerticalLayout*> container) {
	const auto button = AddButtonWithLabel(
		container,
		tr::lng_settings_language(),
		rpl::single(
			Lang::GetInstance().id()
		) | rpl::then(
			Lang::GetInstance().idChanges()
		) | rpl::map([] { return Lang::GetInstance().nativeName(); }),
		st::settingsButton,
		{ &st::menuIconTranslate });
	button->addClickHandler([=] {
		const auto m = button->clickModifiers();
		if ((m & Qt::ShiftModifier) && (m & Qt::AltModifier)) {
			Lang::CurrentCloudManager().switchToLanguage({ u"#custom"_q });
		} else {
			LanguageBox::Show(window->sessionController());
		}
	});
}

void SetupValidatePhoneNumberSuggestion(
		not_null<Window::SessionController*> controller,
		not_null<Ui::VerticalLayout*> container,
		Fn<void(Type)> showOther,
		bool sidebar) {
	if (!controller->session().promoSuggestions().current(
			kSugValidatePhone.utf8())) {
		return;
	}
	const auto mainWrap = AddValidationCard(container, sidebar);
	const auto content = mainWrap->entity();
	const auto label = AddValidationText(
		content,
		sidebar,
		tr::lng_settings_suggestion_phone_number_title(
			lt_phone,
			rpl::single(
				Ui::FormatPhone(controller->session().user()->phone()))),
		tr::lng_settings_suggestion_phone_number_about(
			lt_link,
			tr::lng_collectible_learn_more(
				tr::url(
					tr::lng_settings_suggestion_phone_number_about_link(
						tr::now))),
			tr::marked));
	label->setClickHandlerFilter([=, weak = base::make_weak(controller)](
			const auto &...) {
		HiddenUrlClickHandler::OpenTranslated(
			tr::lng_settings_suggestion_phone_number_about_link,
			QVariant::fromValue(ClickHandlerContext{
				.sessionWindow = weak,
			}));
		return false;
	});

	const auto wrap = AddValidationButtons(content, sidebar);
	const auto yes = Ui::CreateChild<Ui::RoundButton>(
		wrap,
		tr::lng_box_yes(),
		st::inviteLinkButton);
	yes->setFullRadius(true);
	yes->setClickedCallback([=] {
		controller->session().promoSuggestions().dismiss(
			kSugValidatePhone.utf8());
		mainWrap->toggle(false, anim::type::normal);
	});
	const auto no = Ui::CreateChild<Ui::RoundButton>(
		wrap,
		tr::lng_box_no(),
		st::inviteLinkButton);
	no->setFullRadius(true);
	no->setClickedCallback([=] {
		const auto sharedLabel = std::make_shared<base::weak_qptr<Ui::FlatLabel>>();
		const auto height = st::boxLabel.style.font->height;
		const auto customEmojiFactory = [=](
			QStringView data,
			const Ui::Text::MarkedContext &context
		) -> std::unique_ptr<Ui::Text::CustomEmoji> {
			auto repaint = [=] {
				if (*sharedLabel) {
					(*sharedLabel)->update();
				}
			};
			return Lottie::MakeEmoji(
				{ .name = u"change_number"_q, .sizeOverride = Size(height) },
				std::move(repaint));
		};

		controller->uiShow()->show(Box([=](not_null<Ui::GenericBox*> box) {
			box->addButton(tr::lng_box_ok(), [=] { box->closeBox(); });
			*sharedLabel = box->verticalLayout()->add(
				object_ptr<Ui::FlatLabel>(
					box->verticalLayout(),
					tr::lng_settings_suggestion_phone_number_change(
						lt_emoji,
						rpl::single(Ui::Text::SingleCustomEmoji(u"@"_q)),
						tr::marked),
					st::boxLabel,
					st::defaultPopupMenu,
					Ui::Text::MarkedContext{
						.customEmojiFactory = customEmojiFactory,
					}),
				st::boxPadding);
		}));
	});

	wrap->widthValue() | rpl::on_next([=](int width) {
		const auto buttonWidth = (width - st::inviteLinkButtonsSkip) / 2;
		yes->setFullWidth(buttonWidth);
		no->setFullWidth(buttonWidth);
		yes->moveToLeft(0, 0, width);
		no->moveToRight(0, 0, width);
	}, wrap->lifetime());
	if (!sidebar) {
		if (PixelGram::CurrentConfig().classicTelegramSettings) {
			Ui::AddSkip(content);
			Ui::AddSkip(content);
			Ui::AddDivider(content);
			Ui::AddSkip(content);
		} else {
			Ui::AddSkip(content, st::settingsSectionGap);
		}
	}
}

void SetupValidatePasswordSuggestion(
		not_null<Window::SessionController*> controller,
		not_null<Ui::VerticalLayout*> container,
		Fn<void(Type)> showOther,
		bool sidebar) {
	if (!controller->session().promoSuggestions().current(
			Data::PromoSuggestions::SugValidatePassword())
		|| controller->session().promoSuggestions().current(
			kSugValidatePhone.utf8())) {
		return;
	}
	const auto mainWrap = AddValidationCard(container, sidebar);
	const auto content = mainWrap->entity();
	AddValidationText(
		content,
		sidebar,
		tr::lng_settings_suggestion_password_title(),
		tr::lng_settings_suggestion_password_about(tr::marked));

	const auto wrap = AddValidationButtons(content, sidebar);
	const auto yes = Ui::CreateChild<Ui::RoundButton>(
		wrap,
		tr::lng_settings_suggestion_password_yes(),
		st::inviteLinkButton);
	yes->setFullRadius(true);
	yes->setClickedCallback([=] {
		controller->session().promoSuggestions().dismiss(
			Data::PromoSuggestions::SugValidatePassword());
		mainWrap->toggle(false, anim::type::normal);
	});
	const auto no = Ui::CreateChild<Ui::RoundButton>(
		wrap,
		tr::lng_settings_suggestion_password_no(),
		st::inviteLinkButton);
	no->setFullRadius(true);
	no->setClickedCallback([=] {
		showOther(Settings::CloudPasswordSuggestionInputId());
	});

	wrap->widthValue() | rpl::on_next([=](int width) {
		const auto buttonWidth = (width - st::inviteLinkButtonsSkip) / 2;
		yes->setFullWidth(buttonWidth);
		no->setFullWidth(buttonWidth);
		yes->moveToLeft(0, 0, width);
		no->moveToRight(0, 0, width);
	}, wrap->lifetime());
	if (!sidebar) {
		if (PixelGram::CurrentConfig().classicTelegramSettings) {
			Ui::AddSkip(content);
			Ui::AddSkip(content);
			Ui::AddDivider(content);
			Ui::AddSkip(content);
		} else {
			Ui::AddSkip(content, st::settingsSectionGap);
		}
	}
}

bool HasInterfaceScale() {
	return true;
}

void SetupInterfaceScale(
		not_null<Window::Controller*> window,
		not_null<Ui::VerticalLayout*> container,
		bool icon,
		bool sidebar) {
	if (!HasInterfaceScale()) {
		return;
	}

	const auto toggled = Ui::CreateChild<rpl::event_stream<bool>>(
		container.get());

	const auto classic = PixelGram::CurrentConfig().classicTelegramSettings;
	const auto useCard = !classic && !sidebar;
	const auto switched = (cConfigScale() == style::kScaleAuto);
	Ui::RpWidget *card = nullptr;
	Ui::SettingsButton *button = nullptr;
	if (sidebar) {
		button = container->add(
			object_ptr<SidebarButton>(
				container,
				tr::lng_settings_default_scale(),
				&st::menuIconShowInChat,
				SidebarButton::Role::Scale));
		button->toggleOn(toggled->events_starting_with_copy(switched));
	} else if (classic) {
		button = AddButtonWithIcon(
			container,
			tr::lng_settings_default_scale(),
			icon ? st::settingsButton : st::settingsButtonNoIcon,
			{ icon ? &st::menuIconShowInChat : nullptr }
		)->toggleOn(toggled->events_starting_with_copy(switched));
	} else {
		card = container->add(
			object_ptr<Ui::RpWidget>(container.get()),
			QMargins(0, 4, 0, 4));
		card->paintRequest() | rpl::on_next([=] {
			auto p = QPainter(card);
			p.setRenderHint(QPainter::Antialiasing, true);
			p.setPen(Qt::NoPen);
			p.setBrush(st::windowBgOver); // surfaceContainer
			const auto hMargin = 16;
			const auto vMargin = 1;
			p.drawRoundedRect(
				QRect(hMargin, vMargin, card->width() - 2 * hMargin, card->height() - 2 * vMargin),
				24,
				24);
		}, card->lifetime());

		button = CreateButtonWithIcon(
			card,
			tr::lng_settings_default_scale(),
			icon ? st::settingsButton : st::settingsButtonNoIcon,
			{ icon ? &st::menuIconShowInChat : nullptr }
		).release();
		button->setGroupPosition(Ui::GroupPosition::None);
		button->toggleOn(toggled->events_starting_with_copy(switched));
	}

	const auto ratio = style::DevicePixelRatio();
	const auto scaleMin = style::kScaleMin;
	const auto scaleMax = style::MaxScaleForRatio(ratio);
	const auto scaleConfig = cConfigScale();
	const auto step = 5;
	Assert(!((scaleMax - scaleMin) % step));
	auto values = std::vector<int>();
	for (auto i = scaleMin; i != scaleMax; i += step) {
		values.push_back(i);
		if (scaleConfig > i && scaleConfig < i + step) {
			values.push_back(scaleConfig);
		}
	}
	values.push_back(scaleMax);
	const auto valuesCount = int(values.size());

	const auto valueFromScale = [=](int scale) {
		scale = cEvalScale(scale);
		auto result = 0;
		for (const auto value : values) {
			if (scale == value) {
				break;
			}
			++result;
		}
		return ((result == valuesCount) ? (result - 1) : result)
			/ float64(valuesCount - 1);
	};
	const auto &scaleLabelSt = !useCard
		? st::defaultSettingsRightLabel
		: st::settingsScaleLabel;
	auto sliderWithLabel = MakeSliderWithLabel(
		!useCard ? static_cast<QWidget*>(container.get()) : static_cast<QWidget*>(card),
		st::settingsScale,
		scaleLabelSt,
		st::normalFont->spacew * 2,
		scaleLabelSt.style.font->width("300%"),
		true);
	const auto slider = sliderWithLabel.slider;
	const auto label = sliderWithLabel.label;
	slider->setAccessibleName(tr::lng_settings_scale(tr::now));

	if (!useCard) {
		container->add(
			std::move(sliderWithLabel.widget),
			icon ? st::settingsScalePadding : st::settingsBigScalePadding);
	} else {
		const auto sliderRaw = sliderWithLabel.widget.release();
		card->sizeValue() | rpl::on_next([=](QSize size) {
			button->setGeometry(0, 0, size.width(), 56);
			const auto left = icon ? 60 : 32;
			const auto right = 28;
			sliderRaw->setGeometry(left, 56, std::max(size.width() - left - right, 50), 44);
		}, card->lifetime());
		card->resize(card->width(), 56 + 48);
	}

	const auto updateLabel = [=](int scale) {
		const auto labelText = [&](int scale) {
			if constexpr (Platform::IsMac()) {
				return QString::number(scale) + '%';
			} else {
				const auto handle = window->widget()->windowHandle();
				const auto ratio = handle->devicePixelRatio();
				return QString::number(base::SafeRound(scale * ratio)) + '%';
			}
		};
		label->setText(labelText(cEvalScale(scale)));
	};
	updateLabel(cConfigScale());

	const auto inSetScale = container->lifetime().make_state<bool>();
	const auto setScale = [=](int scale, const auto &repeatSetScale) -> void {
		if (*inSetScale) {
			return;
		}
		*inSetScale = true;
		const auto guard = gsl::finally([=] { *inSetScale = false; });

		updateLabel(scale);
		toggled->fire(scale == style::kScaleAuto);
		slider->setValue(valueFromScale(scale));
		if (cEvalScale(scale) != cEvalScale(cConfigScale())) {
			const auto confirmed = crl::guard(button, [=] {
				cSetConfigScale(scale);
				Local::writeSettings();
				Core::Restart();
			});
			const auto cancelled = crl::guard(button, [=](Fn<void()> close) {
				base::call_delayed(
					st::defaultSettingsSlider.duration,
					button,
					[=] { repeatSetScale(cConfigScale(), repeatSetScale); });
				close();
			});
			window->show(Ui::MakeConfirmBox({
				.text = tr::lng_settings_need_restart(),
				.confirmed = confirmed,
				.cancelled = cancelled,
				.confirmText = tr::lng_settings_restart_now(),
			}));
		} else if (scale != cConfigScale()) {
			cSetConfigScale(scale);
			Local::writeSettings();
		}
	};

	const auto shown = container->lifetime().make_state<bool>();
	const auto togglePreview = SetupScalePreview(window, slider);
	const auto toggleForScale = [=](int scale) {
		scale = cEvalScale(scale);
		const auto show = *shown
			? ScalePreviewShow::Update
			: ScalePreviewShow::Show;
		*shown = true;
		for (auto i = 0; i != valuesCount; ++i) {
			if (values[i] <= scale
				&& (i + 1 == valuesCount || values[i + 1] > scale)) {
				const auto x = (slider->width() * i) / (valuesCount - 1);
				togglePreview(show, scale, x);
				return;
			}
		}
		togglePreview(show, scale, slider->width() / 2);
	};
	const auto toggleHidePreview = [=] {
		togglePreview(ScalePreviewShow::Hide, 0, 0);
		*shown = false;
	};

	slider->setPseudoDiscrete(
		valuesCount,
		[=](int index) { return values[index]; },
		cConfigScale(),
		[=](int scale) { updateLabel(scale); toggleForScale(scale); },
		[=](int scale) { toggleHidePreview(); setScale(scale, setScale); });

	button->toggledValue(
	) | rpl::map([](bool checked) {
		return checked ? style::kScaleAuto : cEvalScale(cConfigScale());
	}) | rpl::on_next([=](int scale) {
		setScale(scale, setScale);
	}, button->lifetime());

	if (!icon) {
		Ui::AddSkip(container, st::settingsThumbSkip);
	}
}

Type MainId() {
	return Main::Id();
}

object_ptr<AbstractSection> CreateSidebar(
		QWidget *parent,
		not_null<Window::SessionController*> controller,
		not_null<const rpl::variable<Type>*> selection) {
	return object_ptr<Main>(parent, controller, selection.get());
}

void OpenFaq(base::weak_ptr<Window::SessionController> weak) {
	HiddenUrlClickHandler::OpenTranslated(
		tr::lng_settings_faq_link,
		QVariant::fromValue(ClickHandlerContext{
			.sessionWindow = weak,
		}));
}

void OpenFeatures(base::weak_ptr<Window::SessionController> weak) {
	HiddenUrlClickHandler::OpenTranslated(
		tr::lng_telegram_features_url,
		QVariant::fromValue(ClickHandlerContext{
			.sessionWindow = weak,
		}));
}

void OpenAskQuestionConfirm(not_null<Window::SessionController*> window) {
	const auto requestId = std::make_shared<mtpRequestId>();
	const auto sure = [=](Fn<void()> close) {
		if (*requestId) {
			return;
		}
		*requestId = window->session().api().request(
			MTPhelp_GetSupport()
		).done(crl::guard(window, [=](const MTPhelp_Support &result) {
			*requestId = 0;
			result.match([&](const MTPDhelp_support &data) {
				auto &owner = window->session().data();
				if (const auto user = owner.processUser(data.vuser())) {
					window->showPeerHistory(user);
				}
			});
			close();
		})).fail([=] {
			*requestId = 0;
			close();
		}).send();
	};
	window->show(Ui::MakeConfirmBox({
		.text = tr::lng_settings_ask_sure(),
		.confirmed = sure,
		.cancelled = [=](Fn<void()> close) {
			OpenFaq(window);
			close();
		},
		.confirmText = tr::lng_settings_ask_ok(),
		.cancelText = tr::lng_settings_faq_button(),
		.strictCancel = true,
	}));
}

} // namespace Settings
