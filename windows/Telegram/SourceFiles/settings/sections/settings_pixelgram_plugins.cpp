/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "settings/sections/settings_pixelgram_plugins.h"

#include "apiwrap.h"
#include "core/pixelgram_plugins.h"
#include "data/data_channel.h"
#include "data/data_document.h"
#include "data/data_document_media.h"
#include "data/data_file_origin.h"
#include "data/data_peer.h"
#include "data/data_session.h"
#include "ui/image/image.h"
#include "lang/lang_keys.h"
#include "main/main_session.h"
#include "mainwindow.h"
#include "settings/pixelgram_settings.h"
#include "settings/sections/settings_pixelgram.h"
#include "settings/settings_builder.h"
#include "settings/settings_common.h"
#include "settings/settings_common_session.h"
#include "styles/style_boxes.h"
#include "styles/style_dialogs.h"
#include "styles/style_layers.h"
#include "styles/style_menu_icons.h"
#include "styles/style_settings.h"
#include "ui/boxes/confirm_box.h"
#include "ui/layers/generic_box.h"
#include "ui/painter.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/ui_utility.h"
#include "ui/vertical_list.h"
#include "ui/widgets/buttons.h"
#include "ui/widgets/checkbox.h"
#include "ui/widgets/fields/input_field.h"
#include "ui/widgets/labels.h"
#include "ui/widgets/scroll_area.h"
#include "ui/wrap/vertical_layout.h"
#include "window/window_session_controller.h"

#include <QtCore/QDateTime>
#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QJsonArray>
#include <QtCore/QJsonDocument>
#include <QtCore/QJsonObject>
#include <QtCore/QTimer>
#include <QtCore/QUrl>
#include <QtGui/QDesktopServices>
#include <QtGui/QLinearGradient>
#include <QtGui/QMouseEvent>
#include <QtGui/QPainterPath>
#include <QtNetwork/QNetworkAccessManager>
#include <QtNetwork/QNetworkReply>
#include <QtNetwork/QNetworkRequest>
#include <QtWidgets/QFileDialog>

#include <algorithm>
#include <cmath>

namespace Settings {
namespace {

using namespace Builder;
using namespace PixelGram;

constexpr auto kTrustedCatalogFolderSlug = "pPhOtEq00KhjYTc6";

enum class PluginsPageMode {
	Installed,
	Catalog,
};

enum class PluginFilter {
	All,
	Enabled,
	Disabled,
	Errors,
	Pinned,
};

struct CatalogChannelItem {
	not_null<PeerData*> peer;
	QString title;
	QString username;
};

struct CatalogDocItem {
	PeerData *peer = nullptr;
	DocumentData *document = nullptr;
	uint64 docId = 0;
	MsgId msgId = 0;
	QString fileName;
	QString remoteUrl; // Non-empty for Desktop Git/JSON repository plugins
	QString displayTitle;
	QString version;
	QString author;
	QString caption;
	QString iconSpec;
	QStringList categories;
	QString compatibility;
	QString riskLevel;
	QString cachedPath;
	bool metadataLoaded = false;
	bool trusted = true;
	int64 size = 0;
	TimeId date = 0;
};

// Shared Telegram Sticker-Set Icon Resolver (exact Android CatalogPluginCell.kt parity: __icon__ = "setName/index")
struct PluginIconResolver {
	std::map<QString, std::vector<DocumentData*>> sets;
	std::set<QString> loadingSets;
	std::map<QString, std::shared_ptr<Data::DocumentMedia>> media;

	void clearMedia() {
		media.clear();
	}

	[[nodiscard]] Image *resolve(
			not_null<Main::Session*> session,
			const QString &iconSpec,
			Fn<void()> onReady) {
		const auto slash = iconSpec.lastIndexOf('/');
		if (slash <= 0 || slash + 1 >= iconSpec.size()) {
			return nullptr;
		}
		bool ok = false;
		const auto idx = iconSpec.mid(slash + 1).toInt(&ok);
		if (!ok || idx < 0) {
			return nullptr;
		}
		const auto setName = iconSpec.left(slash).trimmed();
		if (setName.isEmpty()) {
			return nullptr;
		}
		const auto key = setName.toLower() + u"/"_q + QString::number(idx);
		if (const auto mit = media.find(key); mit != media.end() && mit->second) {
			auto *m = mit->second.get();
			if (auto *img = m->getStickerSmall()) return img;
			if (auto *img = m->goodThumbnail()) return img;
			if (auto *img = m->thumbnail()) return img;
			return nullptr;
		}
		if (const auto sit = sets.find(setName.toLower()); sit != sets.end()) {
			if (idx < int(sit->second.size()) && sit->second[idx]) {
				const auto doc = sit->second[idx];
				auto view = doc->createMediaView();
				view->checkStickerSmall();
				view->goodThumbnailWanted();
				view->thumbnailWanted(doc->stickerSetOrigin());
				auto *img = view->getStickerSmall()
					? view->getStickerSmall()
					: (view->goodThumbnail() ? view->goodThumbnail() : view->thumbnail());
				if (media.size() >= 40) {
					media.clear();
				}
				media[key] = std::move(view);
				return img;
			}
			return nullptr;
		}
		const auto lowerSet = setName.toLower();
		if (!loadingSets.insert(lowerSet).second) {
			return nullptr;
		}
		session->api().request(MTPmessages_GetStickerSet(
			MTP_inputStickerSetShortName(MTP_string(setName)),
			MTP_int(0)
		)).done([this, session, lowerSet, onReady](const MTPmessages_StickerSet &result) {
			loadingSets.erase(lowerSet);
			std::vector<DocumentData*> docs;
			result.match([&](const MTPDmessages_stickerSet &data) {
				auto &owner = session->data();
				for (const auto &d : data.vdocuments().v) {
					docs.push_back(owner.processDocument(d));
				}
			}, [](const MTPDmessages_stickerSetNotModified &) {});
			sets[lowerSet] = std::move(docs);
			if (onReady) onReady();
		}).fail([this, lowerSet](const MTP::Error &) {
			loadingSets.erase(lowerSet);
			sets[lowerSet] = {};
		}).send();
		return nullptr;
	}
};

[[nodiscard]] PluginIconResolver &GlobalPluginIcons() {
	static PluginIconResolver instance;
	return instance;
}

[[nodiscard]] QString CategoryTitle(const QString &cat) {
	if (cat == u"appearance"_q) return Tr(u"ИНТЕРФЕЙС"_q, u"APPEARANCE"_q);
	if (cat == u"chats"_q) return Tr(u"ЧАТЫ"_q, u"CHATS"_q);
	if (cat == u"media"_q) return Tr(u"МЕДИА"_q, u"MEDIA"_q);
	if (cat == u"privacy"_q) return Tr(u"ПРИВАТНОСТЬ"_q, u"PRIVACY"_q);
	if (cat == u"tools"_q) return Tr(u"ИНСТРУМЕНТЫ"_q, u"TOOLS"_q);
	if (cat == u"integrations"_q) return Tr(u"ИНТЕГРАЦИИ"_q, u"INTEGRATIONS"_q);
	if (cat == u"fun"_q) return Tr(u"РАЗВЛЕЧЕНИЯ"_q, u"FUN"_q);
	if (cat == u"libraries"_q) return Tr(u"БИБЛИОТЕКИ"_q, u"LIBRARIES"_q);
	return Tr(u"ИНСТРУМЕНТЫ"_q, u"TOOLS"_q);
}

[[nodiscard]] QColor CategoryColor(const QString &cat) {
	if (cat == u"appearance"_q) return QColor(0x9C, 0x6B, 0xE6);
	if (cat == u"chats"_q) return QColor(0x4F, 0x93, 0xF2);
	if (cat == u"media"_q) return QColor(0xE8, 0x91, 0x3A);
	if (cat == u"privacy"_q) return QColor(0x3B, 0xB2, 0x73);
	if (cat == u"tools"_q) return QColor(0xE0, 0x63, 0x58);
	if (cat == u"integrations"_q) return QColor(0x2C, 0xA8, 0xC9);
	if (cat == u"fun"_q) return QColor(0xEC, 0x5E, 0x96);
	return QColor(0x7B, 0x87, 0x94);
}

[[nodiscard]] const style::icon &CategoryGlyph(const QString &cat) {
	if (cat == u"appearance"_q) return st::menuIconPalette;
	if (cat == u"chats"_q) return st::menuIconChatBubble;
	if (cat == u"media"_q) return st::menuIconPhoto;
	if (cat == u"privacy"_q) return st::menuIconLock;
	if (cat == u"integrations"_q) return st::menuIconCustomize;
	if (cat == u"fun"_q) return st::menuIconGiftPremium;
	return st::menuIconManage;
}

[[nodiscard]] QString CapabilityTitle(const QString &cap) {
	if (cap == u"code"_q) return Tr(u"</> Код"_q, u"</> Code"_q);
	if (cap == u"account"_q) return Tr(u"Аккаунт"_q, u"Account"_q);
	if (cap == u"files"_q) return Tr(u"Файлы"_q, u"Files"_q);
	if (cap == u"device"_q) return Tr(u"Устройство"_q, u"Device"_q);
	if (cap == u"network"_q) return Tr(u"Сеть"_q, u"Network"_q);
	if (cap == u"app"_q) return Tr(u"Приложение"_q, u"App"_q);
	return cap;
}

void DrawPluginIconSquircle(
		QPainter &p,
		const QRect &rect,
		const QString &seed,
		const QStringList &categories,
		const QString &compat,
		Image *stickerIcon = nullptr) {
	const auto rad = double(rect.width()) * 0.28;
	if (stickerIcon) {
		p.save();
		QPainterPath clip;
		clip.addRoundedRect(QRectF(rect), rad, rad);
		p.setClipPath(clip);
		p.drawPixmap(rect, stickerIcon->pix(rect.size()));
		p.restore();
	} else {
		const auto primaryCat = categories.isEmpty() ? u"tools"_q : categories.front();
		const auto c1 = categories.isEmpty() ? QColor(0x56, 0x67, 0xE8) : CategoryColor(primaryCat);
		const auto c2 = c1.darker(145);
		QLinearGradient grad(rect.topLeft(), rect.bottomRight());
		grad.setColorAt(0.0, c1);
		grad.setColorAt(1.0, c2);
		p.setPen(Qt::NoPen);
		p.setBrush(grad);
		p.drawRoundedRect(QRectF(rect), rad, rad);

		const auto &ico = CategoryGlyph(primaryCat);
		const auto iw = ico.width();
		const auto ih = ico.height();
		ico.paint(
			p,
			rect.center().x() - iw / 2,
			rect.center().y() - ih / 2,
			rect.width(),
			QColor(255, 255, 255, 240));
	}

	// Corner compatibility indicator dot
	if (!compat.isEmpty()) {
		const auto dotSz = std::max(style::ConvertScale(11), rect.width() / 4);
		const auto dotRect = QRectF(
			rect.right() - dotSz + style::ConvertScale(2),
			rect.bottom() - dotSz + style::ConvertScale(2),
			dotSz,
			dotSz);
		const auto dotCol = (compat == u"desktop"_q)
			? QColor(0x3B, 0xB2, 0x73)
			: (compat == u"partial"_q)
				? QColor(0xE8, 0xA8, 0x38)
				: QColor(0x88, 0x8F, 0x99);
		p.setPen(QPen(CurrentM3Roles().surface, std::max(1.5, style::ConvertScale(1.8))));
		p.setBrush(dotCol);
		p.drawEllipse(dotRect);
	}
	(void)seed;
}

[[nodiscard]] QColor Alpha(QColor c, int a) {
	c.setAlpha(a);
	return c;
}

[[nodiscard]] QColor SurfaceCard(bool hovered = false) {
	const auto &roles = CurrentM3Roles();
	auto base = roles.surfaceContainer.isValid() ? roles.surfaceContainer : st::windowBgOver->c;
	const auto page = roles.surface.isValid() ? roles.surface : st::windowBg->c;
	if (std::abs(base.lightness() - page.lightness()) < 6) {
		base = Ui::BlendColors(page, roles.onSurface.isValid() ? roles.onSurface : st::windowFg->c, 0.06);
	}
	return hovered
		? Ui::BlendColors(base, roles.onSurface.isValid() ? roles.onSurface : st::windowFg->c, 0.07)
		: base;
}

[[nodiscard]] QColor HashPluginColor(const QString &seed) {
	static const QColor kPalette[] = {
		QColor(0x56, 0x67, 0xE8),
		QColor(0xE0, 0x5A, 0x47),
		QColor(0x28, 0x9E, 0x72),
		QColor(0xB5, 0x6A, 0x1E),
		QColor(0x8F, 0x54, 0xD4),
		QColor(0x24, 0x86, 0xC8),
		QColor(0xC2, 0x41, 0x6A),
	};
	uint32 h = 2166136261u;
	for (const auto ch : seed) {
		h ^= uint32(ch.unicode());
		h *= 16777619u;
	}
	return kPalette[h % std::size(kPalette)];
}

[[nodiscard]] QString FormatFileSizeShort(int64 bytes) {
	if (bytes >= 1024 * 1024) {
		return u"%1 MB"_q.arg(double(bytes) / (1024.0 * 1024.0), 0, 'f', 1);
	} else if (bytes >= 1024) {
		return u"%1 KB"_q.arg(double(bytes) / 1024.0, 0, 'f', 1);
	}
	return u"%1 B"_q.arg(bytes);
}

void DrawM3Switch(QPainter &p, const QRectF &r, bool on) {
	const auto &roles = CurrentM3Roles();
	const auto rad = r.height() / 2.0;
	if (on) {
		p.setPen(Qt::NoPen);
		p.setBrush(roles.primary.isValid() ? roles.primary : st::windowBgActive->c);
		p.drawRoundedRect(r, rad, rad);
		const auto thumbD = r.height() - style::ConvertScale(6);
		const auto tx = r.right() - thumbD - style::ConvertScale(3);
		const auto ty = r.center().y() - thumbD / 2.0;
		p.setBrush(roles.onPrimary.isValid() ? roles.onPrimary : QColor(255, 255, 255));
		p.drawEllipse(QRectF(tx, ty, thumbD, thumbD));
	} else {
		const auto trackBg = roles.surfaceContainerHighest.isValid()
			? roles.surfaceContainerHighest
			: st::windowBgOver->c;
		const auto outline = roles.outline.isValid() ? roles.outline : st::windowSubTextFg->c;
		p.setPen(QPen(outline, std::max(1.2, style::ConvertScale(1.4))));
		p.setBrush(trackBg);
		p.drawRoundedRect(r.adjusted(0.7, 0.7, -0.7, -0.7), rad, rad);
		const auto thumbD = r.height() - style::ConvertScale(10);
		const auto tx = r.left() + style::ConvertScale(5);
		const auto ty = r.center().y() - thumbD / 2.0;
		p.setPen(Qt::NoPen);
		p.setBrush(outline);
		p.drawEllipse(QRectF(tx, ty, thumbD, thumbD));
	}
}

class PillBtn final : public Ui::AbstractButton {
public:
	PillBtn(
		QWidget *parent,
		QString label,
		bool primary,
		Fn<void()> onClick)
	: AbstractButton(parent)
	, _label(std::move(label))
	, _primary(primary) {
		setCursor(style::cur_pointer);
		setClickedCallback(std::move(onClick));
		auto f = st::semiboldFont->f;
		f.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto fm = QFontMetrics(f);
		resize(
			fm.horizontalAdvance(_label) + style::ConvertScale(24),
			style::ConvertScale(34));
	}

	void setSelected(bool selected) {
		if (_selected != selected) {
			_selected = selected;
			update();
		}
	}

	void setLabel(QString label) {
		_label = std::move(label);
		auto f = st::semiboldFont->f;
		f.setPixelSize(std::max(style::ConvertScale(12), 1));
		const auto fm = QFontMetrics(f);
		resize(
			fm.horizontalAdvance(_label) + style::ConvertScale(24),
			style::ConvertScale(34));
		update();
	}

protected:
	void paintEvent(QPaintEvent *) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto rr = QRectF(rect()).adjusted(0.5, 0.5, -0.5, -0.5);
		const auto r = rr.height() / 2.0;
		QColor bg;
		QColor fg;
		if (_primary) {
			bg = roles.primary.isValid() ? roles.primary : st::windowBgActive->c;
			if (isOver()) bg = Ui::BlendColors(bg, QColor(255, 255, 255), 0.10);
			fg = roles.onPrimary.isValid() ? roles.onPrimary : QColor(255, 255, 255);
			p.setPen(Qt::NoPen);
		} else if (_selected) {
			bg = roles.secondaryContainer.isValid() ? roles.secondaryContainer : st::windowBgOver->c;
			fg = roles.onSecondaryContainer.isValid() ? roles.onSecondaryContainer : st::windowFg->c;
			p.setPen(Qt::NoPen);
		} else {
			bg = SurfaceCard(isOver());
			fg = roles.onSurfaceVariant.isValid() ? roles.onSurfaceVariant : st::windowSubTextFg->c;
			p.setPen(QPen(Alpha(roles.outlineVariant.isValid() ? roles.outlineVariant : st::windowSubTextFg->c, 48), 1.0));
		}
		p.setBrush(bg);
		p.drawRoundedRect(rr, r, r);

		auto f = st::semiboldFont->f;
		f.setPixelSize(std::max(style::ConvertScale(12), 1));
		p.setFont(f);
		p.setPen(fg);
		p.drawText(rect(), Qt::AlignCenter, _label);
	}

private:
	QString _label;
	bool _primary = false;
	bool _selected = false;
};

// Left Sidebar Row (matches exDesktop: icon + title + optional right count, segmented pill selection)
class SidebarNavRow final : public Ui::AbstractButton {
public:
	SidebarNavRow(
		QWidget *parent,
		const style::icon &icon,
		QString title,
		Fn<void()> onClick)
	: AbstractButton(parent)
	, _icon(&icon)
	, _title(std::move(title)) {
		setCursor(style::cur_pointer);
		setClickedCallback(std::move(onClick));
		resize(style::ConvertScale(200), style::ConvertScale(38));
	}

	void setActive(bool active) {
		if (_active != active) {
			_active = active;
			update();
		}
	}

	void setCount(int count) {
		_hasCount = true;
		if (_count != count) {
			_count = count;
			update();
		}
	}

protected:
	void paintEvent(QPaintEvent *) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto r = double(style::ConvertScale(12));
		if (_active) {
			p.setPen(Qt::NoPen);
			p.setBrush(roles.secondaryContainer.isValid() ? roles.secondaryContainer : st::windowBgOver->c);
			p.drawRoundedRect(QRectF(rect()), r, r);
		} else if (isOver()) {
			p.setPen(Qt::NoPen);
			p.setBrush(SurfaceCard(false));
			p.drawRoundedRect(QRectF(rect()), r, r);
		}

		const auto fg = _active
			? (roles.onSecondaryContainer.isValid() ? roles.onSecondaryContainer : st::windowFg->c)
			: (roles.onSurface.isValid() ? roles.onSurface : st::windowFg->c);
		const auto icoFg = _active
			? (roles.primary.isValid() ? roles.primary : st::windowActiveTextFg->c)
			: (roles.onSurfaceVariant.isValid() ? roles.onSurfaceVariant : st::windowSubTextFg->c);

		const auto padL = style::ConvertScale(12);
		const auto iy = (height() - _icon->height()) / 2;
		_icon->paint(p, padL, iy, width(), icoFg);

		const auto textL = padL + _icon->width() + style::ConvertScale(10);
		auto textR = width() - style::ConvertScale(12);
		if (_hasCount) {
			const auto cntStr = QString::number(_count);
			auto cFont = st::semiboldFont->f;
			cFont.setPixelSize(std::max(style::ConvertScale(12), 1));
			const auto cw = QFontMetrics(cFont).horizontalAdvance(cntStr);
			p.setFont(cFont);
			p.setPen(_active ? roles.primary : roles.onSurfaceVariant);
			p.drawText(QRect(textR - cw, 0, cw, height()), Qt::AlignRight | Qt::AlignVCenter, cntStr);
			textR -= cw + style::ConvertScale(8);
		}
		auto tFont = st::semiboldFont->f;
		tFont.setPixelSize(std::max(style::ConvertScale(13), 1));
		p.setFont(tFont);
		p.setPen(fg);
		p.drawText(
			QRect(textL, 0, std::max(20, textR - textL), height()),
			Qt::AlignLeft | Qt::AlignVCenter,
			QFontMetrics(tFont).elidedText(_title, Qt::ElideRight, std::max(20, textR - textL)));
	}

private:
	const style::icon *_icon = nullptr;
	QString _title;
	bool _active = false;
	bool _hasCount = false;
	int _count = 0;
};

void ShowPluginSettingsBox(
		not_null<Window::SessionController*> controller,
		const PluginInfo &plugin) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(plugin.name));
		box->setWidth(st::boxWideWidth);

		const auto container = box->verticalLayout();
		const auto pid = plugin.id;

		if (plugin.settings.empty()) {
			Ui::AddSkip(container, 12);
			container->add(
				object_ptr<Ui::FlatLabel>(
					container,
					Tr(u"У этого плагина нет настраиваемых параметров."_q, u"This plugin has no configurable settings."_q),
					st::boxLabel),
				st::boxRowPadding);
		} else {
			for (const auto &item : plugin.settings) {
				if (item.type == u"header"_q) {
					Ui::AddSkip(container, 8);
					Ui::AddSubsectionTitle(container, rpl::single(item.text));
				} else if (item.type == u"divider"_q) {
					Ui::AddSkip(container, 6);
					Ui::AddDivider(container);
					Ui::AddSkip(container, 6);
				} else if (item.type == u"text"_q) {
					container->add(
						object_ptr<Ui::FlatLabel>(container, item.text, st::boxLabel),
						st::boxRowPadding);
				} else if (item.type == u"switch"_q) {
					const auto cb = container->add(
						object_ptr<Ui::Checkbox>(container, item.text, item.value.toBool()),
						st::boxRowPadding);
					const auto key = item.key;
					cb->checkedChanges() | rpl::on_next([=](bool val) {
						Plugins().updatePluginSetting(pid, key, val);
					}, cb->lifetime());
					if (!item.subtext.isEmpty()) {
						container->add(
							object_ptr<Ui::FlatLabel>(container, item.subtext, st::boxDividerLabel),
							QMargins(st::boxRowPadding.left(), 2, st::boxRowPadding.right(), 6));
					}
				} else if (item.type == u"input"_q) {
					Ui::AddSkip(container, 6);
					container->add(
						object_ptr<Ui::FlatLabel>(container, item.text, st::boxLabel),
						st::boxRowPadding);
					const auto field = container->add(
						object_ptr<Ui::InputField>(
							container,
							st::dialogsFilter,
							rpl::single(item.subtext.isEmpty() ? item.text : item.subtext),
							item.value.toString()),
						st::boxRowPadding);
					const auto key = item.key;
					field->changes() | rpl::on_next([=] {
						Plugins().updatePluginSetting(pid, key, field->getLastText());
					}, field->lifetime());
				} else if (item.type == u"selector"_q && !item.items.empty()) {
					Ui::AddSkip(container, 6);
					container->add(
						object_ptr<Ui::FlatLabel>(container, item.text, st::boxLabel),
						st::boxRowPadding);
					const auto group = std::make_shared<Ui::RadiobuttonGroup>(item.value.toInt());
					for (auto i = 0; i < int(item.items.size()); ++i) {
						container->add(
							object_ptr<Ui::Radiobutton>(container, group, i, item.items[i]),
							QMargins(st::boxRowPadding.left(), 4, st::boxRowPadding.right(), 4));
					}
					const auto key = item.key;
					group->setChangedCallback([=](int idx) {
						Plugins().updatePluginSetting(pid, key, idx);
					});
				}
			}
		}

		Ui::AddSkip(container, 12);
		box->addButton(tr::lng_close(), [=] { box->closeBox(); });
	}));
}

void ShowEngineSettingsBox(not_null<Window::SessionController*> controller) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setTitle(rpl::single(Tr(u"Настройки движка плагинов"_q, u"Plugins Engine Settings"_q)));
		box->setWidth(st::boxWideWidth);

		const auto list = box->verticalLayout();
		auto &pm = Plugins();
		const auto statusText = pm.isRunning()
			? Tr(u"Статус: Работает (Python %1)\nИнтерпретатор: %2"_q, u"Status: Running (Python %1)\nInterpreter: %2"_q).arg(pm.pythonVersion(), pm.pythonExecutable())
			: Tr(u"Статус: Остановлен\n%1"_q, u"Status: Stopped\n%1"_q).arg(pm.lastEngineError());
		list->add(
			object_ptr<Ui::FlatLabel>(list, statusText, st::boxLabel),
			st::boxRowPadding);

		Ui::AddSkip(list, 10);
		Ui::AddSubsectionTitle(list, rpl::single(Tr(u"Путь к Python 3 (необязательно)"_q, u"Custom Python 3 path (optional)"_q)));
		const auto pyField = list->add(
			object_ptr<Ui::InputField>(
				list,
				st::dialogsFilter,
				rpl::single(Tr(u"Автоопределение (оставьте пустым)"_q, u"Auto-detect (leave empty)"_q)),
				pm.customPythonPath()),
			st::boxRowPadding);

		Ui::AddSkip(list, 12);
		const auto row = list->add(object_ptr<Ui::RpWidget>(list), st::boxRowPadding);
		row->resize(100, style::ConvertScale(38));
		const auto applyBtn = Ui::CreateChild<PillBtn>(
			row,
			Tr(u"Применить и перезапустить"_q, u"Apply & Restart"_q),
			true,
			[=] {
				Plugins().setCustomPythonPath(pyField->getLastText().trimmed());
				controller->showToast(
					Plugins().isRunning()
						? Tr(u"Движок работает (Python %1)"_q, u"Engine running (Python %1)"_q).arg(Plugins().pythonVersion())
						: Tr(u"Не удалось запустить Python-движок"_q, u"Failed to start Python engine"_q));
				box->closeBox();
			});
		const auto folderBtn = Ui::CreateChild<PillBtn>(
			row,
			Tr(u"Открыть папку"_q, u"Open folder"_q),
			false,
			[=] {
				QDesktopServices::openUrl(QUrl::fromLocalFile(Plugins().installedDir()));
			});
		row->widthValue() | rpl::on_next([=](int w) {
			const auto gap = style::ConvertScale(M3Tokens::CornerSmall);
			const auto x = applyBtn->width() + gap;
			const auto wrap = x + folderBtn->width() > w;
			folderBtn->move(wrap ? 0 : x, wrap ? applyBtn->height() + gap : 0);
			row->resize(w, folderBtn->y() + folderBtn->height());
		}, row->lifetime());

		Ui::AddSkip(list, 12);
		const auto unkToggle = list->add(
			object_ptr<Ui::SettingsButton>(
				list,
				rpl::single(Tr(u"Разрешить неизвестные источники"_q, u"Allow unknown sources"_q)),
				st::settingsButtonNoIcon));
		unkToggle->toggleOn(rpl::single(pm.allowUnknownSources()));
		unkToggle->toggledChanges() | rpl::on_next([=](bool on) {
			Plugins().setAllowUnknownSources(on);
		}, unkToggle->lifetime());
		list->add(
			object_ptr<Ui::FlatLabel>(
				list,
				Tr(
					u"Разрешает установку .plugin файлов с компьютера и из непроверенных каналов."_q,
					u"Allows installing .plugin files from local disk or untrusted channels."_q),
				st::boxDividerLabel),
			st::boxRowPadding);

		Ui::AddSkip(list, 14);
		Ui::AddSubsectionTitle(list, rpl::single(Tr(u"Журнал воркера"_q, u"Worker Log"_q)));
		const auto logs = pm.recentLogs();
		QString logText;
		const auto start = std::max(0, int(logs.size()) - 14);
		for (auto i = start; i < logs.size(); ++i) {
			if (!logText.isEmpty()) logText.append('\n');
			logText.append(logs[i]);
		}
		if (logText.isEmpty()) {
			logText = Tr(u"Журнал пуст."_q, u"No log entries yet."_q);
		}
		list->add(
			object_ptr<Ui::FlatLabel>(list, logText, st::boxDividerLabel),
			st::boxRowPadding);

		Ui::AddSkip(list, 10);
		box->addButton(tr::lng_close(), [=] { box->closeBox(); });
	}));
}

class InstalledPluginCard final : public Ui::RpWidget {
public:
	InstalledPluginCard(
		QWidget *parent,
		not_null<Main::Session*> session,
		PluginInfo info,
		Fn<void(bool)> onToggle,
		Fn<void()> onSettings,
		Fn<void()> onTogglePin,
		Fn<void()> onUninstall)
	: RpWidget(parent)
	, _session(session)
	, _info(std::move(info))
	, _onToggle(std::move(onToggle))
	, _onSettings(std::move(onSettings))
	, _onTogglePin(std::move(onTogglePin))
	, _onUninstall(std::move(onUninstall)) {
		setMouseTracking(true);
		resize(style::ConvertScale(260), style::ConvertScale(158));
		_session->downloaderTaskFinished() | rpl::on_next([=] {
			if (!_info.iconSpec.isEmpty()) update();
		}, lifetime());
	}

protected:
	void enterEventHook(QEnterEvent *) override {
		_hovered = true;
		update();
	}

	void leaveEventHook(QEvent *) override {
		_hovered = false;
		_hoverZone = 0;
		update();
	}

	void mouseMoveEvent(QMouseEvent *e) override {
		const auto pos = e->pos();
		int z = 0;
		if (switchRect().contains(pos)) z = 1;
		else if (!_info.settings.empty() && settingsBtnRect().contains(pos)) z = 2;
		else if (pinBtnRect().contains(pos)) z = 3;
		else if (removeBtnRect().contains(pos)) z = 4;
		if (z != _hoverZone) {
			_hoverZone = z;
			setCursor(z > 0 ? style::cur_pointer : style::cur_default);
			update();
		}
	}

	void mousePressEvent(QMouseEvent *e) override {
		if (e->button() != Qt::LeftButton) {
			return;
		}
		const auto pos = e->pos();
		if (switchRect().contains(pos)) {
			if (_onToggle) _onToggle(!_info.enabled);
		} else if (!_info.settings.empty() && settingsBtnRect().contains(pos)) {
			if (_onSettings) _onSettings();
		} else if (pinBtnRect().contains(pos)) {
			if (_onTogglePin) _onTogglePin();
		} else if (removeBtnRect().contains(pos)) {
			if (_onUninstall) _onUninstall();
		}
	}

	void paintEvent(QPaintEvent *) override {
		auto p = QPainter(this);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto r = double(style::ConvertScale(18));
		p.setPen(Qt::NoPen);
		p.setBrush(SurfaceCard(_hovered));
		p.drawRoundedRect(QRectF(rect()), r, r);

		const auto pad = style::ConvertScale(14);
		const auto icoSz = style::ConvertScale(38);
		const auto icoRect = QRect(pad, pad, icoSz, icoSz);
		auto *stickerImg = _info.iconSpec.isEmpty()
			? nullptr
			: GlobalPluginIcons().resolve(_session, _info.iconSpec, crl::guard(this, [=] { update(); }));
		DrawPluginIconSquircle(p, icoRect, _info.id, _info.categories, _info.compatibility, stickerImg);

		DrawM3Switch(p, switchRect(), _info.enabled);

		const auto textL = pad + icoSz + style::ConvertScale(10);
		const auto textR = int(switchRect().left()) - style::ConvertScale(8);
		const auto textW = std::max(30, textR - textL);

		auto tFont = st::semiboldFont->f;
		tFont.setPixelSize(std::max(style::ConvertScale(13), 1));
		p.setFont(tFont);
		p.setPen(roles.onSurface);
		p.drawText(
			QRect(textL, pad, textW, style::ConvertScale(19)),
			Qt::AlignLeft | Qt::AlignVCenter,
			QFontMetrics(tFont).elidedText(_info.name, Qt::ElideRight, textW));

		auto mFont = st::normalFont->f;
		mFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		p.setFont(mFont);
		p.setPen(roles.onSurfaceVariant);
		const auto metaStr = u"v%1 • %2"_q.arg(_info.version, _info.author);
		p.drawText(
			QRect(textL, pad + style::ConvertScale(19), textW, style::ConvertScale(16)),
			Qt::AlignLeft | Qt::AlignVCenter,
			QFontMetrics(mFont).elidedText(metaStr, Qt::ElideRight, textW));

		const auto descTop = pad + icoSz + style::ConvertScale(10);
		const auto descH = height() - descTop - style::ConvertScale(38);
		const auto descRect = QRect(pad, descTop, width() - pad * 2, std::max(16, descH));
		auto dFont = st::normalFont->f;
		dFont.setPixelSize(std::max(style::ConvertScale(12), 1));
		p.setFont(dFont);
		if (!_info.error.isEmpty()) {
			p.setPen(QColor(0xE0, 0x4E, 0x4E));
			p.drawText(descRect, Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap, _info.error);
		} else {
			p.setPen(roles.onSurfaceVariant);
			p.drawText(descRect, Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap, _info.description);
		}

		const auto drawActionIcon = [&](const QRect &br, const style::icon &ico, bool active, bool hover, bool danger) {
			if (hover || active) {
				auto bg = danger
					? QColor(0xE0, 0x4E, 0x4E, 36)
					: (active
						? (roles.secondaryContainer.isValid() ? roles.secondaryContainer : st::windowBgOver->c)
						: Alpha(roles.onSurface, 18));
				p.setPen(Qt::NoPen);
				p.setBrush(bg);
				p.drawEllipse(br);
			}
			const auto fg = danger
				? QColor(0xE0, 0x4E, 0x4E)
				: (active
					? (roles.primary.isValid() ? roles.primary : st::windowActiveTextFg->c)
					: (roles.onSurfaceVariant.isValid() ? roles.onSurfaceVariant : st::windowSubTextFg->c));
			ico.paint(p, br.center().x() - ico.width() / 2, br.center().y() - ico.height() / 2, width(), fg);
		};

		if (!_info.settings.empty()) {
			drawActionIcon(settingsBtnRect(), st::menuIconSettings, false, _hoverZone == 2, false);
		}
		drawActionIcon(pinBtnRect(), st::menuIconPin, _info.pinned, _hoverZone == 3, false);
		drawActionIcon(removeBtnRect(), st::menuIconDelete, false, _hoverZone == 4, true);
	}

private:
	QRectF switchRect() const {
		const auto w = style::ConvertScale(40);
		const auto h = style::ConvertScale(22);
		const auto pad = style::ConvertScale(14);
		return QRectF(width() - pad - w, pad + style::ConvertScale(8), w, h);
	}

	QRect settingsBtnRect() const {
		const auto sz = style::ConvertScale(28);
		return QRect(style::ConvertScale(10), height() - sz - style::ConvertScale(8), sz, sz);
	}

	QRect pinBtnRect() const {
		const auto sz = style::ConvertScale(28);
		const auto left = _info.settings.empty()
			? style::ConvertScale(10)
			: (style::ConvertScale(10) + sz + style::ConvertScale(4));
		return QRect(left, height() - sz - style::ConvertScale(8), sz, sz);
	}

	QRect removeBtnRect() const {
		const auto sz = style::ConvertScale(28);
		return QRect(width() - sz - style::ConvertScale(10), height() - sz - style::ConvertScale(8), sz, sz);
	}

	not_null<Main::Session*> _session;
	PluginInfo _info;
	Fn<void(bool)> _onToggle;
	Fn<void()> _onSettings;
	Fn<void()> _onTogglePin;
	Fn<void()> _onUninstall;
	bool _hovered = false;
	int _hoverZone = 0;
};

class ResponsiveCardsGrid final : public Ui::RpWidget {
public:
	ResponsiveCardsGrid(QWidget *parent, bool listMode, int cardHeight)
	: RpWidget(parent)
	, _listMode(listMode)
	, _cardHeight(cardHeight) {}

	void addCard(not_null<QWidget*> card) {
		card->setParent(this);
		card->show();
		_cards.push_back(card);
		relayout(width());
	}

protected:
	int resizeGetHeight(int newWidth) override {
		return relayout(newWidth);
	}

private:
	int relayout(int availW) {
		if (_cards.empty()) {
			return 0;
		}
		const auto gap = style::ConvertScale(10);
		const auto cols = _listMode
			? 1
			: (availW >= style::ConvertScale(540) ? 2 : 1);
		const auto cardW = std::max(style::ConvertScale(180), (availW - gap * (cols - 1)) / cols);
		for (auto i = 0; i < int(_cards.size()); ++i) {
			const auto col = i % cols;
			const auto row = i / cols;
			_cards[i]->setGeometry(
				col * (cardW + gap),
				row * (_cardHeight + gap),
				cardW,
				_cardHeight);
		}
		const auto rows = (int(_cards.size()) + cols - 1) / cols;
		return rows * _cardHeight + std::max(0, rows - 1) * gap;
	}

	bool _listMode = false;
	int _cardHeight = 158;
	std::vector<QWidget*> _cards;
};

class ChipsWrap final : public Ui::RpWidget {
public:
	explicit ChipsWrap(QWidget *parent) : RpWidget(parent) {}

	void addChip(not_null<QWidget*> w) {
		w->setParent(this);
		w->show();
		_items.push_back(w);
		relayout(width());
	}

protected:
	int resizeGetHeight(int newWidth) override {
		return relayout(newWidth);
	}

private:
	int relayout(int availW) {
		const auto gx = style::ConvertScale(8);
		const auto gy = style::ConvertScale(8);
		auto x = 0, y = 0, rh = 0;
		const auto lim = std::max(availW, style::ConvertScale(140));
		for (auto *w : _items) {
			const auto sz = w->size();
			if (x > 0 && x + sz.width() > lim) {
				x = 0;
				y += rh + gy;
				rh = 0;
			}
			w->move(x, y);
			x += sz.width() + gx;
			rh = std::max(rh, sz.height());
		}
		return y + rh;
	}

	std::vector<QWidget*> _items;
};

// Wide 2-Column MD3 Expressive Plugins Modal (matches exDesktop + Android Telegram Catalog)
void BuildPluginsModalContent(
		not_null<Ui::GenericBox*> box,
		not_null<Window::SessionController*> controller) {
	Plugins().ensureInitialized();

	box->boxClosing() | rpl::on_next([] {
		GlobalPluginIcons().clearMedia();
	}, box->lifetime());

	box->setStyle(st::peerQrBox);
	box->setNoContentMargin(true);
	const auto outer = controller->widget()->size();
	const auto inset = st::boxRadius / 2;
	const auto modalW = std::clamp(
		outer.width() - 2 * inset,
		style::ConvertScale(540),
		style::ConvertScale(880));
	const auto modalH = std::clamp(
		outer.height() - 2 * st::boxRadius,
		style::ConvertScale(320),
		style::ConvertScale(540));
	box->setWidth(modalW);

	const auto root = box->addRow(
		object_ptr<Ui::RpWidget>(box),
		QMargins(0, 0, 0, 0));
	root->resize(modalW, modalH);

	const auto sidebarW = style::ConvertScale(224);

	// ---- Left Sidebar ----
	const auto sidebar = Ui::CreateChild<Ui::ScrollArea>(root);
	const auto sideLayout = sidebar->setOwnedWidget(
		object_ptr<Ui::VerticalLayout>(sidebar));

	// Top Back / Title row in sidebar
	const auto sideTitle = sideLayout->add(
		object_ptr<Ui::RpWidget>(sideLayout),
		QMargins(style::ConvertScale(14), style::ConvertScale(14), style::ConvertScale(14), style::ConvertScale(10)));
	sideTitle->resize(100, style::ConvertScale(28));
	sideTitle->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(sideTitle);
		auto f = st::semiboldFont->f;
		f.setPixelSize(std::max(style::ConvertScale(17), 1));
		p.setFont(f);
		p.setPen(CurrentM3Roles().onSurface);
		p.drawText(sideTitle->rect(), Qt::AlignLeft | Qt::AlignVCenter, Tr(u"Плагины"_q, u"Plugins"_q));
	}, sideTitle->lifetime());

	// Engine Status Card + Switch
	const auto engineCard = sideLayout->add(
		object_ptr<Ui::RpWidget>(sideLayout),
		QMargins(style::ConvertScale(10), style::ConvertScale(2), style::ConvertScale(10), style::ConvertScale(6)));
	engineCard->resize(100, style::ConvertScale(56));
	engineCard->setCursor(style::cur_pointer);
	engineCard->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(engineCard);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		const auto r = double(style::ConvertScale(14));
		p.setPen(Qt::NoPen);
		p.setBrush(SurfaceCard(false));
		p.drawRoundedRect(QRectF(engineCard->rect()), r, r);

		const auto swW = style::ConvertScale(38);
		const auto swH = style::ConvertScale(22);
		const auto swRect = QRectF(
			engineCard->width() - swW - style::ConvertScale(10),
			(engineCard->height() - swH) / 2.0,
			swW,
			swH);
		DrawM3Switch(p, swRect, Plugins().engineEnabled());

		const auto textW = std::max(40, int(swRect.left()) - style::ConvertScale(18));
		auto tFont = st::semiboldFont->f;
		tFont.setPixelSize(std::max(style::ConvertScale(13), 1));
		p.setFont(tFont);
		p.setPen(roles.onSurface);
		p.drawText(
			QRect(style::ConvertScale(12), style::ConvertScale(9), textW, style::ConvertScale(18)),
			Qt::AlignLeft | Qt::AlignVCenter,
			Tr(u"Движок плагинов"_q, u"Plugins Engine"_q));

		auto sFont = st::normalFont->f;
		sFont.setPixelSize(std::max(style::ConvertScale(11), 1));
		p.setFont(sFont);
		const auto running = Plugins().isRunning();
		const auto sub = running
			? Tr(u"Работает • Py %1"_q, u"Running • Py %1"_q).arg(Plugins().pythonVersion())
			: (!Plugins().engineEnabled()
				? Tr(u"Выключен"_q, u"Stopped"_q)
				: Tr(u"Ошибка Python"_q, u"Python Error"_q));
		p.setPen(running ? roles.primary : (!Plugins().engineEnabled() ? roles.onSurfaceVariant : QColor(0xE0, 0x4E, 0x4E)));
		p.drawText(
			QRect(style::ConvertScale(12), style::ConvertScale(29), textW, style::ConvertScale(16)),
			Qt::AlignLeft | Qt::AlignVCenter,
			QFontMetrics(sFont).elidedText(sub, Qt::ElideRight, textW));
	}, engineCard->lifetime());
	engineCard->events() | rpl::filter([](not_null<QEvent*> e) {
		return e->type() == QEvent::MouseButtonRelease;
	}) | rpl::on_next([=](not_null<QEvent*> e) {
		if (static_cast<QMouseEvent*>(e.get())->button() == Qt::LeftButton) {
			Plugins().setEngineEnabled(!Plugins().engineEnabled());
			engineCard->update();
		}
	}, engineCard->lifetime());

	// State shared across left & right panes
	struct ModalState {
		PluginsPageMode mode = PluginsPageMode::Installed;
		PluginFilter filter = PluginFilter::All;
		bool listMode = false;
		bool catalogChannelsLoading = false;
		bool catalogChannelsLoaded = false;
		QString catalogStatus;
		std::vector<CatalogChannelItem> channels;
		int selectedChannelIdx = -1;
		QString selectedGitRepo;
		bool catalogDocsLoading = false;
		QString catalogCategory; // "" = All, "desktop" = Desktop-compatible only, or category id
		std::vector<CatalogDocItem> docs;
		std::set<QString> downloadingFiles;
		std::map<uint64, QString> prefetchingDocs; // docId -> cachePath
		uint64 pendingReviewDocId = 0;
		rpl::lifetime catalogLifetime;
	};
	const auto st = std::make_shared<ModalState>();
	const auto nam = new QNetworkAccessManager(box.get());
	const auto rebuildRight = std::make_shared<Fn<void()>>();
	const auto syncSidebar = std::make_shared<Fn<void()>>();
	const auto loadCatalogChannels = std::make_shared<Fn<void()>>();
	const auto loadChannelDocs = std::make_shared<Fn<void(int)>>();
	const auto loadGitRepoDocs = std::make_shared<Fn<void(QString)>>();
	const auto pumpMetadataPrefetch = std::make_shared<Fn<void()>>();

	const auto navPad = QMargins(style::ConvertScale(10), style::ConvertScale(2), style::ConvertScale(10), style::ConvertScale(2));
	const auto engineSettingsNav = sideLayout->add(
		object_ptr<SidebarNavRow>(sideLayout, st::menuIconSettings, Tr(u"Настройки движка"_q, u"Engine Settings"_q), [=] {
			ShowEngineSettingsBox(controller);
		}),
		navPad);
	const auto catalogNav = sideLayout->add(
		object_ptr<SidebarNavRow>(sideLayout, st::menuIconCustomize, Tr(u"Каталог плагинов"_q, u"Plugin Catalog"_q), [=] {
			st->mode = PluginsPageMode::Catalog;
			(*syncSidebar)();
			if (!st->catalogChannelsLoaded && !st->catalogChannelsLoading) {
				(*loadCatalogChannels)();
			}
			(*rebuildRight)();
		}),
		navPad);

	// Filters header
	const auto filtHdr = sideLayout->add(
		object_ptr<Ui::RpWidget>(sideLayout),
		QMargins(style::ConvertScale(16), style::ConvertScale(14), style::ConvertScale(16), style::ConvertScale(4)));
	filtHdr->resize(100, style::ConvertScale(22));
	filtHdr->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(filtHdr);
		auto f = st::semiboldFont->f;
		f.setPixelSize(std::max(style::ConvertScale(12), 1));
		p.setFont(f);
		p.setPen(CurrentM3Roles().primary);
		p.drawText(filtHdr->rect(), Qt::AlignLeft | Qt::AlignVCenter, Tr(u"Фильтры"_q, u"Filters"_q));
	}, filtHdr->lifetime());

	auto makeFilterRow = [&](PluginFilter f, const style::icon &ico, const QString &label) {
		return sideLayout->add(
			object_ptr<SidebarNavRow>(sideLayout, ico, label, [=] {
				st->mode = PluginsPageMode::Installed;
				st->filter = f;
				(*syncSidebar)();
				(*rebuildRight)();
			}),
			navPad);
	};
	const auto fAll = makeFilterRow(PluginFilter::All, st::menuIconManage, Tr(u"Все"_q, u"All"_q));
	const auto fEnabled = makeFilterRow(PluginFilter::Enabled, st::menuIconShowInChat, Tr(u"Включены"_q, u"Enabled"_q));
	const auto fDisabled = makeFilterRow(PluginFilter::Disabled, st::menuIconLock, Tr(u"Выключены"_q, u"Disabled"_q));
	const auto fErrors = makeFilterRow(PluginFilter::Errors, st::menuIconInfo, Tr(u"С ошибками"_q, u"With Errors"_q));
	const auto fPinned = makeFilterRow(PluginFilter::Pinned, st::menuIconPin, Tr(u"Закреплённые"_q, u"Pinned"_q));

	// ---- Right Main Area ----
	const auto rightPane = Ui::CreateChild<Ui::RpWidget>(root);

	// Top Bar: Search pill + View toggle + Install button + Close button
	const auto topRow = Ui::CreateChild<Ui::RpWidget>(rightPane);
	const auto searchField = Ui::CreateChild<Ui::InputField>(
		topRow,
		st::dialogsFilter,
		rpl::single(Tr(u"Поиск по названию, автору или описанию…"_q, u"Search by name, author or description…"_q)));
	const auto viewToggleBtn = Ui::CreateChild<PillBtn>(
		topRow,
		Tr(u"Сетка"_q, u"Grid"_q),
		false,
		[=] {
			st->listMode = !st->listMode;
			(*rebuildRight)();
		});
	// Android-style Security & Compatibility Plugin Inspection Modal (with 30s malicious cooldown)
	const auto showReviewBox = [=](
			const PluginSecurityReport &report,
			bool alreadyInstalled,
			Fn<void()> onConfirmedInstall) {
		controller->show(Box([=](not_null<Ui::GenericBox*> reviewBox) {
			reviewBox->setStyle(st::peerQrBox);
			reviewBox->setNoContentMargin(true);
			const auto rw = style::ConvertScale(460);
			reviewBox->setWidth(rw);

			const auto list = reviewBox->verticalLayout();
			const auto pad = style::ConvertScale(18);
			const auto &roles = CurrentM3Roles();

			// Top Header Card (Icon + Name + Version/Author + Trusted/Unknown Source + Compat)
			const auto hero = list->add(object_ptr<Ui::RpWidget>(list));
			hero->resize(rw, style::ConvertScale(176));
			auto *sessionPtr = &controller->session();
			sessionPtr->downloaderTaskFinished() | rpl::on_next([=] {
				if (!report.iconSpec.isEmpty()) hero->update();
			}, hero->lifetime());
			hero->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(hero);
				PainterHighQualityEnabler hq(p);
				const auto &r = CurrentM3Roles();
				// Rounded top corners matching st::boxRadius so the modal never clips into sharp top corners!
				QPainterPath topBg;
				const auto br = double(st::boxRadius);
				const auto hr = QRectF(hero->rect());
				topBg.moveTo(hr.left(), hr.bottom());
				topBg.lineTo(hr.left(), hr.top() + br);
				topBg.quadTo(hr.left(), hr.top(), hr.left() + br, hr.top());
				topBg.lineTo(hr.right() - br, hr.top());
				topBg.quadTo(hr.right(), hr.top(), hr.right(), hr.top() + br);
				topBg.lineTo(hr.right(), hr.bottom());
				topBg.closeSubpath();
				p.setPen(Qt::NoPen);
				p.setBrush(r.surface);
				p.drawPath(topBg);

				const auto icoSz = style::ConvertScale(60);
				const auto icoRect = QRect((hero->width() - icoSz) / 2, style::ConvertScale(18), icoSz, icoSz);
				auto *stickerImg = report.iconSpec.isEmpty()
					? nullptr
					: GlobalPluginIcons().resolve(sessionPtr, report.iconSpec, crl::guard(hero, [=] { hero->update(); }));
				DrawPluginIconSquircle(p, icoRect, report.id, report.categories, report.compatibility, stickerImg);

				auto tf = st::semiboldFont->f;
				tf.setPixelSize(std::max(style::ConvertScale(17), 1));
				p.setFont(tf);
				p.setPen(r.onSurface);
				p.drawText(
					QRect(pad, icoRect.bottom() + style::ConvertScale(10), hero->width() - pad * 2, style::ConvertScale(24)),
					Qt::AlignCenter,
					QFontMetrics(tf).elidedText(report.name, Qt::ElideRight, hero->width() - pad * 2));

				auto mf = st::normalFont->f;
				mf.setPixelSize(std::max(style::ConvertScale(12), 1));
				p.setFont(mf);
				p.setPen(r.onSurfaceVariant);
				const auto meta = Tr(u"Версия %1 • %2"_q, u"Version %1 • %2"_q)
					.arg(report.version, report.author);
				p.drawText(
					QRect(pad, icoRect.bottom() + style::ConvertScale(34), hero->width() - pad * 2, style::ConvertScale(18)),
					Qt::AlignCenter,
					QFontMetrics(mf).elidedText(meta, Qt::ElideRight, hero->width() - pad * 2));

				// Source & Compatibility pills centered
				const auto pillH = style::ConvertScale(24);
				const auto pillY = icoRect.bottom() + style::ConvertScale(58);
				const auto srcText = report.trusted
					? Tr(u"✓ Доверенный источник"_q, u"✓ Trusted source"_q)
					: Tr(u"⚠ Неизвестный источник"_q, u"⚠ Unknown source"_q);
				const auto srcBg = report.trusted ? QColor(0x3B, 0xB2, 0x73, 42) : QColor(0xE0, 0x4E, 0x4E, 46);
				const auto srcFg = report.trusted ? QColor(0x52, 0xD1, 0x8C) : QColor(0xF0, 0x78, 0x78);

				const auto compText = (report.compatibility == u"desktop"_q)
					? Tr(u"✓ Для ПК"_q, u"✓ Desktop ready"_q)
					: (report.compatibility == u"partial"_q)
						? Tr(u"⚡ Адаптер ПК"_q, u"⚡ Desktop adapter"_q)
						: Tr(u"⚠ Только Android"_q, u"⚠ Android only"_q);
				const auto compBg = (report.compatibility == u"desktop"_q)
					? QColor(0x3B, 0xB2, 0x73, 38)
					: (report.compatibility == u"partial"_q)
						? QColor(0xE8, 0xA8, 0x38, 42)
						: QColor(0x9A, 0x9A, 0xA4, 42);
				const auto compFg = (report.compatibility == u"desktop"_q)
					? QColor(0x52, 0xD1, 0x8C)
					: (report.compatibility == u"partial"_q)
						? QColor(0xF2, 0xBD, 0x52)
						: r.onSurfaceVariant;

				auto pf = st::semiboldFont->f;
				pf.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(pf);
				const auto pfm = QFontMetrics(pf);
				const auto w1 = pfm.horizontalAdvance(srcText) + style::ConvertScale(18);
				const auto w2 = pfm.horizontalAdvance(compText) + style::ConvertScale(18);
				const auto gap = style::ConvertScale(8);
				const auto startX = (hero->width() - (w1 + gap + w2)) / 2;

				p.setPen(Qt::NoPen);
				p.setBrush(srcBg);
				p.drawRoundedRect(QRectF(startX, pillY, w1, pillH), pillH / 2.0, pillH / 2.0);
				p.setPen(srcFg);
				p.drawText(QRect(startX, pillY, w1, pillH), Qt::AlignCenter, srcText);

				p.setPen(Qt::NoPen);
				p.setBrush(compBg);
				p.drawRoundedRect(QRectF(startX + w1 + gap, pillY, w2, pillH), pillH / 2.0, pillH / 2.0);
				p.setPen(compFg);
				p.drawText(QRect(startX + w1 + gap, pillY, w2, pillH), Qt::AlignCenter, compText);
			}, hero->lifetime());

			const auto cardM = QMargins(pad, style::ConvertScale(6), pad, style::ConvertScale(6));

			// Description Card
			if (!report.description.isEmpty() || !report.compatReason.isEmpty()) {
				const auto descCard = list->add(object_ptr<Ui::RpWidget>(list), cardM);
				const auto fullDesc = report.description.isEmpty()
					? report.compatReason
					: (report.description + u"\n\n"_q + report.compatReason);
				auto df = st::normalFont->f;
				df.setPixelSize(std::max(style::ConvertScale(12), 1));
				const auto innerW = rw - pad * 2 - style::ConvertScale(28);
				const auto textH = QFontMetrics(df).boundingRect(
					QRect(0, 0, innerW, 1000),
					Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap,
					fullDesc).height();
				descCard->resize(rw - pad * 2, std::min(style::ConvertScale(150), textH + style::ConvertScale(24)));
				descCard->paintRequest() | rpl::on_next([=] {
					auto p = QPainter(descCard);
					PainterHighQualityEnabler hq(p);
					p.setPen(Qt::NoPen);
					p.setBrush(SurfaceCard(false));
					p.drawRoundedRect(QRectF(descCard->rect()), style::ConvertScale(16), style::ConvertScale(16));
					p.setFont(df);
					p.setPen(CurrentM3Roles().onSurface);
					p.drawText(
						descCard->rect().adjusted(style::ConvertScale(14), style::ConvertScale(12), -style::ConvertScale(14), -style::ConvertScale(12)),
						Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap,
						fullDesc);
				}, descCard->lifetime());
			}

			// Security Analysis Card (matching Android screenshot #7!)
			const auto secCard = list->add(object_ptr<Ui::RpWidget>(list), cardM);
			const auto isMalicious = (report.riskLevel == u"malicious"_q);
			const auto isDangerous = (report.riskLevel == u"dangerous"_q);
			const auto isWarning = (report.riskLevel == u"warning"_q);
			const auto findingsCount = std::min(3, int(report.findings.size()));
			const auto secCardH = style::ConvertScale(124) + findingsCount * style::ConvertScale(34);
			secCard->resize(rw - pad * 2, secCardH);
			secCard->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(secCard);
				PainterHighQualityEnabler hq(p);
				const auto &r = CurrentM3Roles();
				p.setPen(Qt::NoPen);
				p.setBrush(SurfaceCard(false));
				p.drawRoundedRect(QRectF(secCard->rect()), style::ConvertScale(16), style::ConvertScale(16));

				const auto p14 = style::ConvertScale(14);
				const auto badgeSz = style::ConvertScale(36);
				const auto accentCol = (isMalicious || isDangerous)
					? QColor(0xE0, 0x4E, 0x4E)
					: (isWarning ? QColor(0xE8, 0xA8, 0x38) : QColor(0x3B, 0xB2, 0x73));
				p.setBrush(Alpha(accentCol, 38));
				p.drawRoundedRect(QRectF(p14, p14, badgeSz, badgeSz), style::ConvertScale(10), style::ConvertScale(10));
				auto bf = st::semiboldFont->f;
				bf.setPixelSize(std::max(style::ConvertScale(16), 1));
				p.setFont(bf);
				p.setPen(accentCol);
				p.drawText(QRect(p14, p14, badgeSz, badgeSz), Qt::AlignCenter,
					(isMalicious || isDangerous) ? u"!"_q : (isWarning ? u"!"_q : u"✓"_q));

				const auto hx = p14 + badgeSz + style::ConvertScale(12);
				const auto hw = secCard->width() - hx - p14;
				auto hf = st::semiboldFont->f;
				hf.setPixelSize(std::max(style::ConvertScale(13), 1));
				p.setFont(hf);
				p.setPen((isMalicious || isDangerous) ? QColor(0xF0, 0x78, 0x78) : r.onSurface);
				const auto secTitle = isMalicious
					? Tr(u"Обнаружен вредоносный код!"_q, u"Malicious code detected!"_q)
					: isDangerous
						? Tr(u"Обнаружены опасные действия"_q, u"Dangerous actions detected"_q)
						: isWarning
							? Tr(u"Есть предупреждения"_q, u"Warnings found"_q)
							: Tr(u"Проверено • безопасно"_q, u"Verified • safe"_q);
				p.drawText(QRect(hx, p14, hw, style::ConvertScale(18)), Qt::AlignLeft | Qt::AlignVCenter, secTitle);

				auto sf = st::normalFont->f;
				sf.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(sf);
				p.setPen(r.onSurfaceVariant);
				const auto secSub = (isMalicious || isDangerous)
					? Tr(u"Требуется 30 сек на обдумывание перед установкой"_q, u"30s review timer required before install"_q)
					: isWarning
						? Tr(u"Критических и опасных проблем нет"_q, u"No critical or dangerous issues found"_q)
						: Tr(u"Подозрительных вызовов и угроз не обнаружено"_q, u"No suspicious calls or threats detected"_q);
				p.drawText(QRect(hx, p14 + style::ConvertScale(18), hw, style::ConvertScale(16)), Qt::AlignLeft | Qt::AlignVCenter, secSub);

				// Findings list (top 3)
				auto fy = p14 + badgeSz + style::ConvertScale(10);
				for (auto i = 0; i < findingsCount; ++i) {
					const auto &fn = report.findings[i];
					const auto fCol = (fn.severity == u"malicious"_q || fn.severity == u"dangerous"_q)
						? QColor(0xF0, 0x78, 0x78)
						: QColor(0xF2, 0xBD, 0x52);
					p.setFont(hf);
					p.setPen(fCol);
					p.drawText(QRect(p14, fy, secCard->width() - p14 * 2, style::ConvertScale(16)),
						Qt::AlignLeft | Qt::AlignVCenter,
						u"• "_q + fn.title);
					p.setFont(sf);
					p.setPen(r.onSurfaceVariant);
					p.drawText(QRect(p14 + style::ConvertScale(10), fy + style::ConvertScale(15), secCard->width() - p14 * 2 - style::ConvertScale(10), style::ConvertScale(15)),
						Qt::AlignLeft | Qt::AlignVCenter,
						QFontMetrics(sf).elidedText(fn.detail, Qt::ElideRight, secCard->width() - p14 * 2 - style::ConvertScale(10)));
					fy += style::ConvertScale(34);
				}

				// 6 Capability badges (Код, Аккаунт, Файлы, Устройство, Сеть, Приложение)
				const auto allCaps = std::array{
					u"code"_q, u"account"_q, u"files"_q, u"device"_q, u"network"_q, u"app"_q,
				};
				auto cx = p14;
				auto cy = fy + style::ConvertScale(4);
				const auto ch = style::ConvertScale(24);
				auto cf = st::semiboldFont->f;
				cf.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setFont(cf);
				const auto cfm = QFontMetrics(cf);
				for (const auto &cap : allCaps) {
					const auto used = report.capabilities.contains(cap);
					const auto txt = CapabilityTitle(cap);
					const auto cw = cfm.horizontalAdvance(txt) + style::ConvertScale(16);
					if (cx + cw > secCard->width() - p14) {
						cx = p14;
						cy += ch + style::ConvertScale(6);
					}
					p.setPen(Qt::NoPen);
					p.setBrush(used ? Alpha(accentCol, 36) : Alpha(r.onSurface, 12));
					p.drawRoundedRect(QRectF(cx, cy, cw, ch), style::ConvertScale(8), style::ConvertScale(8));
					p.setPen(used ? accentCol : Alpha(r.onSurfaceVariant, 130));
					p.drawText(QRect(cx, cy, cw, ch), Qt::AlignCenter, txt);
					cx += cw + style::ConvertScale(6);
				}
			}, secCard->lifetime());

			// Bottom Action CTA (Blocked Unknown Source / 30s Malicious Cooldown / Install)
			const auto ctaWrap = list->add(object_ptr<Ui::RpWidget>(list), QMargins(pad, style::ConvertScale(8), pad, style::ConvertScale(16)));
			ctaWrap->resize(rw - pad * 2, style::ConvertScale(54));

			struct CtaState {
				int secondsLeft = 0;
				bool blockedUnknown = false;
				bool androidOnly = false;
				bool installed = false;
			};
			const auto ctaSt = ctaWrap->lifetime().make_state<CtaState>();
			ctaSt->installed = alreadyInstalled;
			ctaSt->androidOnly = (report.compatibility == u"android_only"_q);
			ctaSt->blockedUnknown = !ctaSt->androidOnly && !report.trusted && !Plugins().allowUnknownSources();
			ctaSt->secondsLeft = (!alreadyInstalled && !ctaSt->androidOnly && !ctaSt->blockedUnknown) ? report.cooldownSeconds : 0;

			const auto ctaBtn = Ui::CreateChild<Ui::AbstractButton>(ctaWrap);
			ctaBtn->setGeometry(0, 0, rw - pad * 2, style::ConvertScale(48));
			ctaBtn->setCursor(ctaSt->androidOnly ? style::cur_default : style::cur_pointer);

			const auto timer = new QTimer(ctaWrap);
			timer->setInterval(1000);
			QObject::connect(timer, &QTimer::timeout, ctaWrap, [=] {
				if (ctaSt->secondsLeft > 0) {
					ctaSt->secondsLeft--;
					ctaBtn->update();
				}
				if (ctaSt->secondsLeft <= 0) {
					timer->stop();
				}
			});
			if (ctaSt->secondsLeft > 0) {
				timer->start();
			}

			ctaBtn->paintRequest() | rpl::on_next([=] {
				auto p = QPainter(ctaBtn);
				PainterHighQualityEnabler hq(p);
				const auto &r = CurrentM3Roles();
				const auto waiting = ctaSt->secondsLeft > 0;
				const auto dangerBg = (isMalicious || isDangerous) && !ctaSt->androidOnly && !ctaSt->blockedUnknown && !ctaSt->installed;
				QColor bg = (ctaSt->installed || ctaSt->androidOnly)
					? SurfaceCard(false)
					: (ctaSt->blockedUnknown
						? Alpha(r.primary, 130)
						: (waiting
							? Alpha(QColor(0xE0, 0x4E, 0x4E), 90)
							: (dangerBg ? QColor(0xE0, 0x4E, 0x4E) : r.primary)));
				QColor fg = (ctaSt->installed || ctaSt->androidOnly)
					? r.onSurfaceVariant
					: (dangerBg ? QColor(255, 255, 255) : r.onPrimary);
				p.setPen(Qt::NoPen);
				p.setBrush(bg);
				p.drawRoundedRect(QRectF(ctaBtn->rect()), style::ConvertScale(24), style::ConvertScale(24));

				auto tf = st::semiboldFont->f;
				tf.setPixelSize(std::max(style::ConvertScale(13), 1));
				auto sf = st::normalFont->f;
				sf.setPixelSize(std::max(style::ConvertScale(11), 1));
				p.setPen(fg);
				if (ctaSt->androidOnly) {
					p.setFont(tf);
					p.drawText(QRect(0, style::ConvertScale(6), ctaBtn->width(), style::ConvertScale(18)),
						Qt::AlignCenter, Tr(u"Несовместим с ПК (Только Android)"_q, u"Incompatible with PC (Android only)"_q));
					p.setFont(sf);
					p.drawText(QRect(0, style::ConvertScale(24), ctaBtn->width(), style::ConvertScale(16)),
						Qt::AlignCenter, Tr(u"Использует Android DEX / Java UI-хуки"_q, u"Requires Android DEX / Java UI hooks"_q));
				} else if (ctaSt->blockedUnknown) {
					p.setFont(tf);
					p.drawText(QRect(0, style::ConvertScale(6), ctaBtn->width(), style::ConvertScale(18)),
						Qt::AlignCenter, Tr(u"Установка заблокирована"_q, u"Installation blocked"_q));
					p.setFont(sf);
					p.drawText(QRect(0, style::ConvertScale(24), ctaBtn->width(), style::ConvertScale(16)),
						Qt::AlignCenter, Tr(u"Нажмите, чтобы разрешить неизвестные источники"_q, u"Click to allow unknown sources"_q));
				} else if (ctaSt->installed) {
					p.setFont(tf);
					p.drawText(ctaBtn->rect(), Qt::AlignCenter, Tr(u"Уже установлен ✓"_q, u"Already installed ✓"_q));
				} else if (waiting) {
					p.setFont(tf);
					p.drawText(QRect(0, style::ConvertScale(6), ctaBtn->width(), style::ConvertScale(18)),
						Qt::AlignCenter, Tr(u"Подождите %1 сек…"_q, u"Wait %1s…"_q).arg(ctaSt->secondsLeft));
					p.setFont(sf);
					p.drawText(QRect(0, style::ConvertScale(24), ctaBtn->width(), style::ConvertScale(16)),
						Qt::AlignCenter, Tr(u"Внимательно проверьте предупреждения выше"_q, u"Carefully review the warnings above"_q));
				} else {
					p.setFont(tf);
					p.drawText(ctaBtn->rect(), Qt::AlignCenter,
						dangerBg
							? Tr(u"Установить на свой риск"_q, u"Install at your own risk"_q)
							: Tr(u"Установить плагин"_q, u"Install plugin"_q));
				}
			}, ctaBtn->lifetime());

			ctaBtn->setClickedCallback([=] {
				if (ctaSt->androidOnly) {
					controller->showToast(Tr(
						u"Этот плагин использует Android DEX/Java UI и не может работать на ПК"_q,
						u"This plugin relies on Android DEX/Java UI and cannot run on Desktop"_q));
					return;
				}
				if (ctaSt->installed) {
					reviewBox->closeBox();
					return;
				}
				if (ctaSt->blockedUnknown) {
					controller->show(Ui::MakeConfirmBox({
						.text = Tr(
							u"Плагины из неизвестных источников не проверялись командой PixelGram и могут получить доступ к вашим данным и сообщениям. Разрешить установку?"_q,
							u"Plugins from unknown sources are not vetted and can access your data and messages. Allow unknown sources?"_q),
						.confirmed = [=](Fn<void()> closeConfirm) {
							Plugins().setAllowUnknownSources(true);
							ctaSt->blockedUnknown = false;
							ctaSt->secondsLeft = report.cooldownSeconds;
							if (ctaSt->secondsLeft > 0) {
								timer->start();
							}
							ctaBtn->update();
							closeConfirm();
						},
						.confirmText = rpl::single(Tr(u"Разрешить"_q, u"Allow"_q)),
					}));
					return;
				}
				if (ctaSt->secondsLeft > 0) {
					return;
				}
				reviewBox->closeBox();
				if (onConfirmedInstall) {
					onConfirmedInstall();
				}
			});
			(void)roles;
		}));
	};

	const auto installBtn = Ui::CreateChild<PillBtn>(
		topRow,
		Tr(u"+ Установить"_q, u"+ Install"_q),
		true,
		[=] {
			const auto path = QFileDialog::getOpenFileName(
				box.get(),
				Tr(u"Выберите файл плагина"_q, u"Choose a plugin file"_q),
				QString(),
				u"PixelGram / exteraGram Plugins (*.plugin *.py)"_q);
			if (path.isEmpty()) {
				return;
			}
			const auto rep = Plugins().analyzePluginFile(path, /*trustedSource=*/false);
			showReviewBox(rep, Plugins().isFileNameInstalled(QFileInfo(path).fileName()), [=] {
				QString err;
				if (Plugins().installPluginFromFile(path, &err)) {
					st->mode = PluginsPageMode::Installed;
					(*syncSidebar)();
					controller->showToast(Tr(u"Плагин установлен и включён"_q, u"Plugin installed & enabled"_q));
				} else if (!err.isEmpty()) {
					controller->showToast(err);
				}
			});
		});
	const auto closeBtn = Ui::CreateChild<Ui::IconButton>(topRow, st::boxTitleClose);
	closeBtn->setClickedCallback([=] { box->closeBox(); });

	const auto scroll = Ui::CreateChild<Ui::ScrollArea>(rightPane);
	const auto rightContent = scroll->setOwnedWidget(object_ptr<Ui::VerticalLayout>(scroll));

	const auto layoutRoot = [=](QSize s) {
		const auto h = s.height() - 2 * inset;
		sidebar->setGeometry(inset, inset, sidebarW, h);
		sideLayout->resizeToWidth(sidebarW);

		const auto rx = inset + sidebarW;
		const auto rw = s.width() - rx - inset;
		rightPane->setGeometry(rx, inset, rw, h);
		const auto pad = style::ConvertScale(M3Tokens::CornerMedium);
		const auto gap = style::ConvertScale(M3Tokens::CornerSmall);
		const auto rowH = std::max(closeBtn->height(), searchField->height());
		closeBtn->move(rw - closeBtn->width(), (rowH - closeBtn->height()) / 2);
		installBtn->move(
			closeBtn->x() - installBtn->width() - gap,
			(rowH - installBtn->height()) / 2);
		viewToggleBtn->move(
			installBtn->x() - viewToggleBtn->width() - gap,
			(rowH - viewToggleBtn->height()) / 2);
		const auto available = viewToggleBtn->x() - pad - gap;
		const auto stacked = available < style::ConvertScale(120);
		const auto topH = stacked ? rowH * 2 + gap : rowH;
		topRow->setGeometry(0, 0, rw, topH);
		searchField->resizeToWidth(stacked ? rw - 2 * pad : available);
		searchField->move(pad, topH - (rowH + searchField->height()) / 2);
		scroll->setGeometry(0, topH, rw, h - topH);
		rightContent->resizeToWidth(rw);
	};
	root->sizeValue() | rpl::on_next(layoutRoot, root->lifetime());

	root->paintRequest() | rpl::on_next([=] {
		auto p = QPainter(root);
		PainterHighQualityEnabler hq(p);
		const auto &roles = CurrentM3Roles();
		p.setPen(Qt::NoPen);
		p.setBrush(roles.surface.isValid() ? roles.surface : st::windowBg->c);
		p.drawRoundedRect(QRectF(root->rect()), st::boxRadius, st::boxRadius);
		const auto radius = style::ConvertScale(M3Tokens::CornerLargeIncreased);
		p.setBrush(roles.surfaceContainerLow.isValid()
			? roles.surfaceContainerLow
			: st::windowBgOver->c);
		p.drawRoundedRect(QRectF(sidebar->geometry()), radius, radius);
	}, root->lifetime());

	// Background metadata prefetch (caches .plugin files <= 256 KB to parse real name/version/author/categories/risk)
	const auto applyCachedMetadata = [=](CatalogDocItem &item) {
		if (item.cachedPath.isEmpty() || !QFileInfo::exists(item.cachedPath) || QFileInfo(item.cachedPath).size() <= 0) {
			return false;
		}
		const auto rep = Plugins().analyzePluginFile(item.cachedPath, /*trustedSource=*/true);
		if (!rep.name.isEmpty()) item.displayTitle = rep.name;
		item.version = rep.version;
		item.author = rep.author;
		if (!rep.description.isEmpty()) item.caption = rep.description;
		item.iconSpec = rep.iconSpec;
		item.categories = rep.categories;
		item.compatibility = rep.compatibility;
		item.riskLevel = rep.riskLevel;
		item.metadataLoaded = true;
		return true;
	};

	*pumpMetadataPrefetch = [=] {
		if (st->prefetchingDocs.size() >= 3) {
			return;
		}
		const auto cacheDir = Plugins().catalogCacheDir();
		for (auto &d : st->docs) {
			if (st->prefetchingDocs.size() >= 3) {
				break;
			}
			if (d.metadataLoaded || !d.document || !d.peer || d.size <= 0 || d.size > 256 * 1024) {
				continue;
			}
			if (st->prefetchingDocs.contains(d.docId)) {
				continue;
			}
			const auto cachePath = cacheDir + u"/"_q + QString::number(d.docId) + u".plugin"_q;
			d.cachedPath = cachePath;
			if (applyCachedMetadata(d)) {
				continue;
			}
			st->prefetchingDocs[d.docId] = cachePath;
			d.document->save(Data::FileOrigin(FullMsgId(d.peer->id, d.msgId)), cachePath);
		}
	};

	// ---- Desktop Git / JSON Plugin Repository Loader (GitHub repo or direct index.json URL) ----
	*loadGitRepoDocs = [=](QString rawUrl) {
		st->selectedChannelIdx = -1;
		st->selectedGitRepo = rawUrl;
		st->catalogDocsLoading = true;
		st->docs.clear();
		st->prefetchingDocs.clear();
		(*rebuildRight)();

		auto indexUrl = rawUrl.trimmed();
		if (indexUrl.startsWith(u"https://github.com/"_q, Qt::CaseInsensitive) && !indexUrl.endsWith(u".json"_q, Qt::CaseInsensitive)) {
			auto tail = indexUrl.mid(QString(u"https://github.com/"_q).size());
			while (tail.endsWith('/')) tail.chop(1);
			indexUrl = u"https://raw.githubusercontent.com/"_q + tail + u"/main/index.json"_q;
		}
		QNetworkRequest req{ QUrl(indexUrl) };
		req.setRawHeader("User-Agent", "PixelGram-Desktop");
		req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
		const auto weakBox = base::make_weak(box.get());
		auto *reply = nam->get(req);
		QObject::connect(reply, &QNetworkReply::finished, box.get(), [=] {
			reply->deleteLater();
			if (!weakBox || st->selectedGitRepo != rawUrl) return;
			std::vector<CatalogDocItem> parsed;
			if (reply->error() == QNetworkReply::NoError) {
				const auto doc = QJsonDocument::fromJson(reply->readAll());
				QJsonArray arr;
				if (doc.isObject()) {
					arr = doc.object().value(u"plugins"_q).toArray();
				} else if (doc.isArray()) {
					arr = doc.array();
				}
				uint64 fakeId = 900000000ULL;
				for (const auto &v : arr) {
					const auto o = v.toObject();
					const auto fUrl = o.value(u"file_url"_q).toString(o.value(u"url"_q).toString()).trimmed();
					if (fUrl.isEmpty()) continue;
					auto fn = o.value(u"file_name"_q).toString(QFileInfo(QUrl(fUrl).path()).fileName());
					if (fn.isEmpty()) fn = o.value(u"id"_q).toString(u"plugin"_q) + u".plugin"_q;
					QStringList cats;
					for (const auto &cv : o.value(u"categories"_q).toArray()) {
						if (cv.isString()) cats.append(cv.toString().toLower());
					}
					if (cats.isEmpty()) cats.append(u"tools"_q);
					CatalogDocItem item;
					item.docId = ++fakeId;
					item.fileName = fn;
					item.remoteUrl = fUrl;
					item.displayTitle = o.value(u"name"_q).toString(QFileInfo(fn).completeBaseName());
					item.version = o.value(u"version"_q).toString(u"1.0.0"_q);
					item.author = o.value(u"author"_q).toString(u"Community"_q);
					item.caption = o.value(u"description"_q).toString();
					item.iconSpec = o.value(u"icon"_q).toString();
					item.categories = cats;
					item.compatibility = u"desktop"_q;
					item.riskLevel = u"safe"_q;
					item.metadataLoaded = true;
					item.trusted = false;
					item.size = int64(o.value(u"size"_q).toDouble(0));
					parsed.push_back(std::move(item));
				}
			} else {
				st->catalogStatus = reply->errorString();
			}
			st->catalogDocsLoading = false;
			st->docs = std::move(parsed);
			(*rebuildRight)();
		});
	};

	// ---- Real Android-style Telegram Plugin Catalog Loader (q="" + pagination, matches PluginCatalogController.kt) ----
	*loadChannelDocs = [=](int idx) {
		if (idx < 0 || idx >= int(st->channels.size())) {
			return;
		}
		st->selectedChannelIdx = idx;
		st->selectedGitRepo.clear();
		st->catalogDocsLoading = true;
		st->docs.clear();
		st->prefetchingDocs.clear();
		(*rebuildRight)();

		const auto peer = st->channels[idx].peer;
		auto *session = &controller->session();
		const auto weakBox = base::make_weak(box.get());
		const auto collected = std::make_shared<std::vector<CatalogDocItem>>();
		const auto seenNames = std::make_shared<std::set<QString>>();
		const auto fetchPage = std::make_shared<Fn<void(int, int)>>();
		*fetchPage = [=](int offsetId, int page) {
			session->api().request(MTPmessages_Search(
				MTP_flags(0),
				peer->input(),
				MTP_string(QString()), // Empty query just like Android PluginCatalogController.kt!
				MTP_inputPeerEmpty(),
				MTPInputPeer(),
				MTPVector<MTPReaction>(),
				MTPint(),
				MTP_inputMessagesFilterDocument(),
				MTP_int(0),
				MTP_int(0),
				MTP_int(offsetId),
				MTP_int(0),
				MTP_int(100),
				MTP_int(0),
				MTP_int(0),
				MTP_long(0)
			)).done([=](const MTPmessages_Messages &result) {
				if (!weakBox || st->selectedChannelIdx != idx) return;
				auto &owner = session->data();
				int countInPage = 0;
				int lastId = 0;
				const auto cacheDir = Plugins().catalogCacheDir();
				result.match([&](const MTPDmessages_messagesNotModified &) {
				}, [&](const auto &data) {
					owner.processUsers(data.vusers());
					owner.processChats(data.vchats());
					countInPage = int(data.vmessages().v.size());
					for (const auto &m : data.vmessages().v) {
						m.match([&](const MTPDmessage &msg) {
							lastId = msg.vid().v;
							if (const auto media = msg.vmedia()) {
								media->match([&](const MTPDmessageMediaDocument &md) {
									if (const auto docMtp = md.vdocument()) {
										const auto doc = owner.processDocument(*docMtp);
										const auto fn = doc->filename();
										if (!fn.endsWith(u".plugin"_q, Qt::CaseInsensitive)) {
											return;
										}
										const auto key = fn.toLower();
										if (seenNames->contains(key)) {
											return;
										}
										seenNames->insert(key);
										auto title = QFileInfo(fn).completeBaseName();
										title.replace('_', ' ');
										auto cap = qs(msg.vmessage()).trimmed();
										if (cap.isEmpty()) {
											cap = Tr(u"Плагин из канала %1"_q, u"Plugin from %1"_q).arg(peer->name());
										}
										CatalogDocItem item{
											.peer = peer,
											.document = doc,
											.docId = uint64(doc->id),
											.msgId = msg.vid().v,
											.fileName = fn,
											.displayTitle = title,
											.caption = cap,
											.cachedPath = cacheDir + u"/"_q + QString::number(uint64(doc->id)) + u".plugin"_q,
											.size = doc->size,
											.date = msg.vdate().v,
										};
										applyCachedMetadata(item);
										collected->push_back(std::move(item));
									}
								}, [](const auto &) {});
							}
						}, [](const auto &) {});
					}
				});
				if (countInPage >= 100 && lastId > 0 && page + 1 < 3) {
					(*fetchPage)(lastId, page + 1);
				} else {
					st->catalogDocsLoading = false;
					st->docs = std::move(*collected);
					(*pumpMetadataPrefetch)();
					(*rebuildRight)();
				}
			}).fail([=](const MTP::Error &error) {
				if (!weakBox || st->selectedChannelIdx != idx) return;
				st->catalogDocsLoading = false;
				st->catalogStatus = error.type();
				st->docs = std::move(*collected);
				(*pumpMetadataPrefetch)();
				(*rebuildRight)();
			}).send();
		};
		(*fetchPage)(0, 0);
	};

	*loadCatalogChannels = [=] {
		st->catalogChannelsLoading = true;
		st->catalogStatus.clear();
		st->channels.clear();
		(*rebuildRight)();

		auto *session = &controller->session();
		const auto weakBox = base::make_weak(box.get());
		session->api().checkFilterInvite(
			QString::fromLatin1(kTrustedCatalogFolderSlug),
			[=](const MTPchatlists_ChatlistInvite &result) {
				if (!weakBox) return;
				auto &owner = session->data();
				result.match([&](const auto &data) {
					owner.processUsers(data.vusers());
					owner.processChats(data.vchats());
				});
				auto pushPeers = [&](const MTPVector<MTPPeer> &list) {
					for (const auto &mp : list.v) {
						const auto p = owner.peer(peerFromMTP(mp));
						st->channels.push_back({
							.peer = p,
							.title = p->name(),
							.username = p->username(),
						});
					}
				};
				result.match([&](const MTPDchatlists_chatlistInvite &data) {
					pushPeers(data.vpeers());
				}, [&](const MTPDchatlists_chatlistInviteAlready &data) {
					pushPeers(data.valready_peers());
					pushPeers(data.vmissing_peers());
				});
				st->catalogChannelsLoading = false;
				st->catalogChannelsLoaded = true;
				if (!st->channels.empty()) {
					(*loadChannelDocs)(0);
				} else {
					(*rebuildRight)();
				}
			},
			[=](const MTP::Error &error) {
				if (!weakBox) return;
				st->catalogChannelsLoading = false;
				st->catalogStatus = error.type();
				(*rebuildRight)();
			});
	};

	// Watch completed Telegram document downloads (metadata prefetch + security review + install)
	controller->session().downloaderTaskFinished() | rpl::on_next([=] {
		bool needRebuild = false;

		// 1. Metadata prefetch completions
		if (!st->prefetchingDocs.empty()) {
			std::vector<uint64> doneMeta;
			for (const auto &[docId, cachePath] : st->prefetchingDocs) {
				if (QFileInfo::exists(cachePath) && QFileInfo(cachePath).size() > 0) {
					doneMeta.push_back(docId);
				}
			}
			for (const auto docId : doneMeta) {
				const auto cachePath = st->prefetchingDocs[docId];
				st->prefetchingDocs.erase(docId);
				for (auto &d : st->docs) {
					if (d.docId == docId) {
						d.cachedPath = cachePath;
						applyCachedMetadata(d);
						needRebuild = true;
						if (st->pendingReviewDocId == docId) {
							st->pendingReviewDocId = 0;
							const auto rep = Plugins().analyzePluginFile(cachePath, /*trustedSource=*/true);
							const auto fn = d.fileName;
							showReviewBox(rep, Plugins().isFileNameInstalled(fn), [=] {
								const auto dst = Plugins().installedDir() + u"/"_q + fn;
								QFile::remove(dst);
								if (QFile::copy(cachePath, dst)) {
									Plugins().registerDownloadedPlugin(dst);
									controller->showToast(Tr(u"Установлено: %1"_q, u"Installed: %1"_q).arg(rep.name));
									(*syncSidebar)();
									(*rebuildRight)();
								}
							});
						}
						break;
					}
				}
			}
			if (!doneMeta.empty()) {
				(*pumpMetadataPrefetch)();
			}
		}

		// 2. Direct install downloads
		if (!st->downloadingFiles.empty()) {
			std::vector<QString> finished;
			for (const auto &fn : st->downloadingFiles) {
				const auto full = Plugins().installedDir() + u"/"_q + fn;
				if (QFileInfo::exists(full) && QFileInfo(full).size() > 0) {
					finished.push_back(fn);
				}
			}
			for (const auto &fn : finished) {
				st->downloadingFiles.erase(fn);
				const auto full = Plugins().installedDir() + u"/"_q + fn;
				Plugins().registerDownloadedPlugin(full);
				controller->showToast(Tr(u"Установлено: %1"_q, u"Installed: %1"_q).arg(fn));
				needRebuild = true;
			}
		}

		if (needRebuild) {
			(*syncSidebar)();
			(*rebuildRight)();
		} else {
			// Repaint cards so newly downloaded sticker icons appear immediately
			for (const auto child : rightContent->findChildren<QWidget*>()) {
				child->update();
			}
		}
	}, box->lifetime());

	*syncSidebar = [=] {
		engineCard->update();
		const auto &all = Plugins().plugins();
		int cAll = int(all.size()), cEn = 0, cDis = 0, cErr = 0, cPin = 0;
		for (const auto &p : all) {
			if (p.enabled) ++cEn; else ++cDis;
			if (!p.error.isEmpty()) ++cErr;
			if (p.pinned) ++cPin;
		}
		fAll->setCount(cAll);
		fEnabled->setCount(cEn);
		fDisabled->setCount(cDis);
		fErrors->setCount(cErr);
		fPinned->setCount(cPin);

		catalogNav->setActive(st->mode == PluginsPageMode::Catalog);
		engineSettingsNav->setActive(false);
		fAll->setActive(st->mode == PluginsPageMode::Installed && st->filter == PluginFilter::All);
		fEnabled->setActive(st->mode == PluginsPageMode::Installed && st->filter == PluginFilter::Enabled);
		fDisabled->setActive(st->mode == PluginsPageMode::Installed && st->filter == PluginFilter::Disabled);
		fErrors->setActive(st->mode == PluginsPageMode::Installed && st->filter == PluginFilter::Errors);
		fPinned->setActive(st->mode == PluginsPageMode::Installed && st->filter == PluginFilter::Pinned);
	};

	*rebuildRight = [=] {
		viewToggleBtn->setLabel(st->listMode ? Tr(u"Сетка"_q, u"Grid"_q) : Tr(u"Список"_q, u"List"_q));
		layoutRoot(root->size());
		while (rightContent->count() > 0) {
			delete rightContent->widgetAt(0);
		}
		const auto padM = QMargins(style::ConvertScale(14), style::ConvertScale(6), style::ConvertScale(14), style::ConvertScale(6));
		const auto q = searchField->getLastText().trimmed().toLower();

		if (st->mode == PluginsPageMode::Catalog) {
			// ---- REAL TELEGRAM CATALOG (matching Android PluginCatalogController) ----
			if (st->catalogChannelsLoading) {
				Ui::AddSkip(rightContent, 24);
				rightContent->add(
					object_ptr<Ui::FlatLabel>(
						rightContent,
						Tr(u"Загрузка доверенных каналов каталога Telegram…"_q, u"Loading trusted Telegram plugin catalog channels…"_q),
						st::boxLabel),
					padM);
			} else if (st->channels.empty()) {
				Ui::AddSkip(rightContent, 24);
				rightContent->add(
					object_ptr<Ui::FlatLabel>(
						rightContent,
						Tr(u"Не удалось загрузить каталог каналов. Проверьте подключение к Telegram или нажмите «Обновить»."_q,
							u"Could not load plugin channels. Check your Telegram connection or click Refresh."_q),
						st::boxLabel),
					padM);
				const auto retryWrap = rightContent->add(object_ptr<ChipsWrap>(rightContent), padM);
				retryWrap->addChip(Ui::CreateChild<PillBtn>(retryWrap, Tr(u"Обновить каталог"_q, u"Refresh catalog"_q), true, [=] {
					(*loadCatalogChannels)();
				}));
			} else {
				// Channel selector chips (trusted channels from pPhOtEq00KhjYTc6 + custom Desktop Git/JSON repos)
				const auto chChips = rightContent->add(object_ptr<ChipsWrap>(rightContent), padM);
				for (auto i = 0; i < int(st->channels.size()); ++i) {
					const auto label = st->channels[i].title.isEmpty()
						? (u"@"_q + st->channels[i].username)
						: st->channels[i].title;
					auto *chip = Ui::CreateChild<PillBtn>(chChips, label, false, [=] {
						(*loadChannelDocs)(i);
					});
					chip->setSelected(st->selectedGitRepo.isEmpty() && i == st->selectedChannelIdx);
					chChips->addChip(chip);
				}
				for (const auto &repoUrl : Plugins().customCatalogRepos()) {
					auto label = QUrl(repoUrl).path();
					while (label.startsWith('/')) label.remove(0, 1);
					if (label.isEmpty()) label = repoUrl;
					auto *rchip = Ui::CreateChild<PillBtn>(chChips, u"Git: "_q + label.left(24), false, [=] {
						(*loadGitRepoDocs)(repoUrl);
					});
					rchip->setSelected(st->selectedGitRepo == repoUrl);
					chChips->addChip(rchip);
				}
				auto *addRepoChip = Ui::CreateChild<PillBtn>(chChips, Tr(u"+ ПК-репозиторий"_q, u"+ PC Repo"_q), true, [=] {
					controller->show(Box([=](not_null<Ui::GenericBox*> rbox) {
						rbox->setTitle(rpl::single(Tr(u"Добавить ПК-репозиторий плагинов"_q, u"Add Desktop Plugin Repository"_q)));
						const auto vl = rbox->verticalLayout();
						vl->add(
							object_ptr<Ui::FlatLabel>(
								vl,
								Tr(
									u"Вставьте ссылку на GitHub-репозиторий (с index.json) или прямую ссылку на JSON-каталог плагинов для ПК."_q,
									u"Paste a GitHub repository URL (with index.json) or a direct JSON catalog URL."_q),
								st::boxLabel),
							st::boxRowPadding);
						Ui::AddSkip(vl, 8);
						const auto urlField = vl->add(
							object_ptr<Ui::InputField>(
								vl,
								st::dialogsFilter,
								rpl::single(u"https://github.com/user/desktop-plugins"_q)),
							st::boxRowPadding);
						rbox->addButton(rpl::single(Tr(u"Добавить"_q, u"Add"_q)), [=] {
							const auto u = urlField->getLastText().trimmed();
							if (!u.startsWith(u"https://"_q, Qt::CaseInsensitive)) {
								controller->showToast(Tr(u"Нужна HTTPS-ссылка"_q, u"HTTPS URL required"_q));
								return;
							}
							Plugins().addCatalogRepo(u);
							rbox->closeBox();
							(*loadGitRepoDocs)(u);
						});
						rbox->addButton(tr::lng_cancel(), [=] { rbox->closeBox(); });
					}));
				});
				chChips->addChip(addRepoChip);

				// Category filter chips (matches Android PluginCategory + Desktop filter)
				const auto catChips = rightContent->add(object_ptr<ChipsWrap>(rightContent), padM);
				const std::pair<QString, QString> kCatFilters[] = {
					{ QString(), Tr(u"Все"_q, u"All"_q) },
					{ u"desktop"_q, Tr(u"Для ПК"_q, u"Desktop"_q) },
					{ u"media"_q, Tr(u"Медиа"_q, u"Media"_q) },
					{ u"chats"_q, Tr(u"Чаты"_q, u"Chats"_q) },
					{ u"privacy"_q, Tr(u"Приватность"_q, u"Privacy"_q) },
					{ u"tools"_q, Tr(u"Инструменты"_q, u"Tools"_q) },
					{ u"integrations"_q, Tr(u"Интеграции"_q, u"Integrations"_q) },
					{ u"appearance"_q, Tr(u"Интерфейс"_q, u"Appearance"_q) },
				};
				for (const auto &[cid, clabel] : kCatFilters) {
					auto *cchip = Ui::CreateChild<PillBtn>(catChips, clabel, false, [=] {
						st->catalogCategory = cid;
						(*rebuildRight)();
					});
					cchip->setSelected(st->catalogCategory == cid);
					catChips->addChip(cchip);
				}

				if (st->catalogDocsLoading) {
					Ui::AddSkip(rightContent, 16);
					rightContent->add(
						object_ptr<Ui::FlatLabel>(
							rightContent,
							Tr(u"Ищем .plugin файлы в канале…"_q, u"Scanning channel for .plugin files…"_q),
							st::boxLabel),
						padM);
				} else {
					std::vector<CatalogDocItem> visible;
					for (const auto &d : st->docs) {
						if (!st->catalogCategory.isEmpty()) {
							if (st->catalogCategory == u"desktop"_q) {
								if (!d.metadataLoaded
									|| (d.compatibility != u"desktop"_q && d.compatibility != u"partial"_q)) {
									continue;
								}
							} else if (!d.categories.contains(st->catalogCategory)) {
								continue;
							}
						}
						if (!q.isEmpty()) {
							const auto hay = (d.fileName + u" "_q + d.displayTitle + u" "_q + d.author + u" "_q + d.caption).toLower();
							if (!hay.contains(q)) continue;
						}
						visible.push_back(d);
					}
					if (visible.empty()) {
						Ui::AddSkip(rightContent, 16);
						rightContent->add(
							object_ptr<Ui::FlatLabel>(
								rightContent,
								Tr(u"В этом канале .plugin файлов по запросу не найдено."_q, u"No matching .plugin files found in this channel."_q),
								st::boxDividerLabel),
							padM);
					} else {
						const auto grid = rightContent->add(
							object_ptr<ResponsiveCardsGrid>(rightContent, st->listMode, style::ConvertScale(164)),
							padM);
						for (const auto &item : visible) {
							const auto card = Ui::CreateChild<Ui::RpWidget>(grid);
							card->setCursor(style::cur_pointer);
							const auto installed = Plugins().isFileNameInstalled(item.fileName);
							const auto downloading = st->downloadingFiles.contains(item.fileName)
								|| (st->pendingReviewDocId == item.docId);
							const auto openInspect = [=] {
								const auto cachePath = item.cachedPath.isEmpty()
									? (Plugins().catalogCacheDir() + u"/"_q + QString::number(item.docId) + u".plugin"_q)
									: item.cachedPath;
								auto launchReview = [=](const QString &localPath) {
									const auto rep = Plugins().analyzePluginFile(localPath, item.trusted);
									showReviewBox(rep, Plugins().isFileNameInstalled(item.fileName), [=] {
										const auto dst = Plugins().installedDir() + u"/"_q + item.fileName;
										QFile::remove(dst);
										if (QFile::copy(localPath, dst)) {
											Plugins().registerDownloadedPlugin(dst);
											controller->showToast(Tr(u"Установлено: %1"_q, u"Installed: %1"_q).arg(rep.name));
											(*syncSidebar)();
											(*rebuildRight)();
										}
									});
								};
								if (QFileInfo::exists(cachePath) && QFileInfo(cachePath).size() > 0) {
									launchReview(cachePath);
								} else if (!item.remoteUrl.isEmpty()) {
									QNetworkRequest req{ QUrl(item.remoteUrl) };
									req.setRawHeader("User-Agent", "PixelGram-Desktop");
									req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
									auto *reply = nam->get(req);
									const auto weakBox = base::make_weak(box.get());
									QObject::connect(reply, &QNetworkReply::finished, box.get(), [=] {
										reply->deleteLater();
										if (!weakBox) return;
										if (reply->error() == QNetworkReply::NoError) {
											QFile out(cachePath);
											if (out.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
												out.write(reply->readAll());
												out.close();
												launchReview(cachePath);
											}
										} else {
											controller->showToast(Tr(u"Ошибка загрузки плагина"_q, u"Plugin download failed"_q));
										}
									});
								} else if (item.document && item.peer) {
									st->pendingReviewDocId = item.docId;
									st->prefetchingDocs[item.docId] = cachePath;
									item.document->save(Data::FileOrigin(FullMsgId(item.peer->id, item.msgId)), cachePath);
									(*rebuildRight)();
								}
							};
							const auto btnLabel = installed
								? Tr(u"Установлен ✓"_q, u"Installed ✓"_q)
								: (downloading
									? Tr(u"Проверка…"_q, u"Checking…"_q)
									: Tr(u"Открыть"_q, u"Inspect"_q));
							const auto dlBtn = Ui::CreateChild<PillBtn>(
								card,
								btnLabel,
								!installed && !downloading,
								openInspect);
							card->events() | rpl::filter([](not_null<QEvent*> e) {
								return e->type() == QEvent::MouseButtonRelease;
							}) | rpl::on_next([=](not_null<QEvent*> e) {
								if (static_cast<QMouseEvent*>(e.get())->button() == Qt::LeftButton) {
									openInspect();
								}
							}, card->lifetime());
							card->sizeValue() | rpl::on_next([=](QSize cs) {
								dlBtn->move(
									cs.width() - dlBtn->width() - style::ConvertScale(12),
									cs.height() - dlBtn->height() - style::ConvertScale(10));
							}, card->lifetime());
							card->paintRequest() | rpl::on_next([=] {
								auto p = QPainter(card);
								PainterHighQualityEnabler hq(p);
								const auto &roles = CurrentM3Roles();
								p.setPen(Qt::NoPen);
								p.setBrush(SurfaceCard(false));
								p.drawRoundedRect(QRectF(card->rect()), style::ConvertScale(16), style::ConvertScale(16));

								const auto pad = style::ConvertScale(12);
								const auto icoSz = style::ConvertScale(40);
								const auto icoRect = QRect(pad, pad, icoSz, icoSz);
								auto *stickerImg = item.iconSpec.isEmpty()
									? nullptr
									: GlobalPluginIcons().resolve(
										&controller->session(),
										item.iconSpec,
										crl::guard(card, [=] { card->update(); }));
								DrawPluginIconSquircle(p, icoRect, item.fileName, item.categories, item.compatibility, stickerImg);

								const auto tx = pad + icoSz + style::ConvertScale(10);
								const auto tw = std::max(40, card->width() - tx - pad);
								auto tf = st::semiboldFont->f;
								tf.setPixelSize(std::max(style::ConvertScale(13), 1));
								const auto tfm = QFontMetrics(tf);
								const auto verText = item.version.isEmpty() ? QString() : item.version;
								auto vf = st::semiboldFont->f;
								vf.setPixelSize(std::max(style::ConvertScale(10), 1));
								const auto vfm = QFontMetrics(vf);
								const auto verPillW = verText.isEmpty() ? 0 : (vfm.horizontalAdvance(verText) + style::ConvertScale(12));
								const auto titleAvail = std::max(30, tw - verPillW - (verPillW > 0 ? style::ConvertScale(6) : 0));
								const auto elidedTitle = tfm.elidedText(item.displayTitle, Qt::ElideRight, titleAvail);
								p.setFont(tf);
								p.setPen(roles.onSurface);
								p.drawText(QRect(tx, pad, titleAvail, style::ConvertScale(18)), Qt::AlignLeft | Qt::AlignVCenter, elidedTitle);
								if (verPillW > 0) {
									const auto vx = tx + std::min(titleAvail, tfm.horizontalAdvance(elidedTitle)) + style::ConvertScale(6);
									const auto vRect = QRectF(vx, pad + style::ConvertScale(1), verPillW, style::ConvertScale(16));
									p.setPen(Qt::NoPen);
									p.setBrush(Alpha(roles.onSurface, 20));
									p.drawRoundedRect(vRect, style::ConvertScale(8), style::ConvertScale(8));
									p.setFont(vf);
									p.setPen(roles.onSurfaceVariant);
									p.drawText(vRect, Qt::AlignCenter, verText);
								}

								auto sf = st::normalFont->f;
								sf.setPixelSize(std::max(style::ConvertScale(11), 1));
								p.setFont(sf);
								p.setPen(roles.primary);
								const auto sub = item.author.isEmpty()
									? u"%1 • %2"_q.arg(item.fileName, FormatFileSizeShort(item.size))
									: u"%1 • %2"_q.arg(item.author, FormatFileSizeShort(item.size));
								p.drawText(
									QRect(tx, pad + style::ConvertScale(20), tw, style::ConvertScale(16)),
									Qt::AlignLeft | Qt::AlignVCenter,
									QFontMetrics(sf).elidedText(sub, Qt::ElideRight, tw));

								// Description
								auto df = st::normalFont->f;
								df.setPixelSize(std::max(style::ConvertScale(11), 1));
								p.setFont(df);
								p.setPen(roles.onSurfaceVariant);
								const auto capTop = pad + icoSz + style::ConvertScale(8);
								const auto capH = std::max(16, dlBtn->y() - capTop - style::ConvertScale(6));
								p.drawText(
									QRect(pad, capTop, card->width() - pad * 2, capH),
									Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap,
									item.caption);

								// Bottom-left Category badges + risk badge (matching Android screenshot #6!)
								auto bx = pad;
								const auto by = card->height() - style::ConvertScale(30);
								const auto bh = style::ConvertScale(20);
								auto cf = st::semiboldFont->f;
								cf.setPixelSize(std::max(style::ConvertScale(9), 1));
								p.setFont(cf);
								const auto cfm = QFontMetrics(cf);
								const auto maxBx = dlBtn->x() - style::ConvertScale(8);
								for (const auto &cat : item.categories) {
									const auto lbl = CategoryTitle(cat);
									const auto bw = cfm.horizontalAdvance(lbl) + style::ConvertScale(12);
									if (bx + bw > maxBx) break;
									const auto col = CategoryColor(cat);
									p.setPen(Qt::NoPen);
									p.setBrush(Alpha(col, 42));
									p.drawRoundedRect(QRectF(bx, by, bw, bh), style::ConvertScale(6), style::ConvertScale(6));
									p.setPen(col);
									p.drawText(QRect(bx, by, bw, bh), Qt::AlignCenter, lbl);
									bx += bw + style::ConvertScale(5);
								}
								if (item.riskLevel == u"malicious"_q || item.riskLevel == u"dangerous"_q) {
									const auto rlbl = Tr(u"⚠ РИСК"_q, u"⚠ RISK"_q);
									const auto rw2 = cfm.horizontalAdvance(rlbl) + style::ConvertScale(10);
									if (bx + rw2 <= maxBx) {
										p.setPen(Qt::NoPen);
										p.setBrush(QColor(0xE0, 0x4E, 0x4E, 48));
										p.drawRoundedRect(QRectF(bx, by, rw2, bh), style::ConvertScale(6), style::ConvertScale(6));
										p.setPen(QColor(0xF0, 0x78, 0x78));
										p.drawText(QRect(bx, by, rw2, bh), Qt::AlignCenter, rlbl);
									}
								}
							}, card->lifetime());
							grid->addCard(card);
						}
					}
				}
			}
		} else {
			// ---- INSTALLED PLUGINS VIEW ----
			const auto &all = Plugins().plugins();
			std::vector<PluginInfo> pinned;
			std::vector<PluginInfo> others;
			for (const auto &p : all) {
				bool ok = true;
				switch (st->filter) {
				case PluginFilter::All: ok = true; break;
				case PluginFilter::Enabled: ok = p.enabled; break;
				case PluginFilter::Disabled: ok = !p.enabled; break;
				case PluginFilter::Errors: ok = !p.error.isEmpty(); break;
				case PluginFilter::Pinned: ok = p.pinned; break;
				}
				if (!ok) continue;
				if (!q.isEmpty()) {
					const auto hay = (p.name + u" "_q + p.author + u" "_q + p.description + u" "_q + p.id).toLower();
					if (!hay.contains(q)) continue;
				}
				if (p.pinned) pinned.push_back(p);
				else others.push_back(p);
			}

			if (pinned.empty() && others.empty()) {
				const auto emptyCard = rightContent->add(
					object_ptr<Ui::RpWidget>(rightContent),
					QMargins(style::ConvertScale(14), style::ConvertScale(20), style::ConvertScale(14), style::ConvertScale(10)));
				emptyCard->resize(100, style::ConvertScale(170));
				const auto openCatBtn = Ui::CreateChild<PillBtn>(
					emptyCard,
					Tr(u"Открыть каталог плагинов"_q, u"Open Plugin Catalog"_q),
					true,
					[=] {
						st->mode = PluginsPageMode::Catalog;
						(*syncSidebar)();
						if (!st->catalogChannelsLoaded && !st->catalogChannelsLoading) {
							(*loadCatalogChannels)();
						}
						(*rebuildRight)();
					});
				emptyCard->sizeValue() | rpl::on_next([=](QSize es) {
					openCatBtn->move((es.width() - openCatBtn->width()) / 2, es.height() - openCatBtn->height() - style::ConvertScale(22));
				}, emptyCard->lifetime());
				emptyCard->paintRequest() | rpl::on_next([=] {
					auto p = QPainter(emptyCard);
					PainterHighQualityEnabler hq(p);
					const auto &roles = CurrentM3Roles();
					p.setPen(Qt::NoPen);
					p.setBrush(SurfaceCard(false));
					p.drawRoundedRect(QRectF(emptyCard->rect()), style::ConvertScale(20), style::ConvertScale(20));

					auto tf = st::semiboldFont->f;
					tf.setPixelSize(std::max(style::ConvertScale(16), 1));
					p.setFont(tf);
					p.setPen(roles.onSurface);
					p.drawText(
						QRect(style::ConvertScale(20), style::ConvertScale(28), emptyCard->width() - style::ConvertScale(40), style::ConvertScale(26)),
						Qt::AlignCenter,
						all.empty()
							? Tr(u"Плагинов пока нет"_q, u"No plugins installed yet"_q)
							: Tr(u"Ничего не найдено"_q, u"No matching plugins"_q));

					auto sf = st::normalFont->f;
					sf.setPixelSize(std::max(style::ConvertScale(13), 1));
					p.setFont(sf);
					p.setPen(roles.onSurfaceVariant);
					p.drawText(
						QRect(style::ConvertScale(28), style::ConvertScale(58), emptyCard->width() - style::ConvertScale(56), style::ConvertScale(44)),
						Qt::AlignHCenter | Qt::AlignTop | Qt::TextWordWrap,
						all.empty()
							? Tr(u"Выберите плагин в каталоге или установите файл с компьютера."_q,
								u"Choose a plugin from the catalog or install a file from your computer."_q)
							: Tr(u"Попробуйте изменить поисковый запрос или выбрать другой фильтр слева."_q,
								u"Try a different search query or switch the filter on the left."_q));
				}, emptyCard->lifetime());
			} else {
				auto addGroup = [&](const QString &heading, const std::vector<PluginInfo> &items) {
					if (items.empty()) return;
					const auto hdr = rightContent->add(
						object_ptr<Ui::RpWidget>(rightContent),
						QMargins(style::ConvertScale(16), style::ConvertScale(8), style::ConvertScale(16), style::ConvertScale(2)));
					hdr->resize(100, style::ConvertScale(22));
					hdr->paintRequest() | rpl::on_next([=] {
						auto p = QPainter(hdr);
						auto f = st::semiboldFont->f;
						f.setPixelSize(std::max(style::ConvertScale(12), 1));
						p.setFont(f);
						p.setPen(CurrentM3Roles().primary);
						p.drawText(hdr->rect(), Qt::AlignLeft | Qt::AlignVCenter, heading);
					}, hdr->lifetime());

					const auto grid = rightContent->add(
						object_ptr<ResponsiveCardsGrid>(rightContent, st->listMode, style::ConvertScale(156)),
						padM);
					for (const auto &pl : items) {
						const auto pid = pl.id;
						const auto pname = pl.name;
						const auto isPinned = pl.pinned;
						auto *card = Ui::CreateChild<InstalledPluginCard>(
							grid,
							&controller->session(),
							pl,
							[=](bool on) { Plugins().setPluginEnabled(pid, on); },
							[=] {
								if (const auto latest = Plugins().findPlugin(pid)) {
									ShowPluginSettingsBox(controller, *latest);
								}
							},
							[=] { Plugins().setPluginPinned(pid, !isPinned); },
							[=] {
								controller->show(Ui::MakeConfirmBox({
									.text = Tr(u"Удалить плагин «%1»?"_q, u"Uninstall plugin \"%1\"?"_q).arg(pname),
									.confirmed = [=](Fn<void()> close) {
										Plugins().uninstallPlugin(pid);
										close();
									},
									.confirmText = tr::lng_box_delete(),
								}));
							});
						grid->addCard(card);
					}
				};
				addGroup(Tr(u"Закреплённые"_q, u"Pinned"_q), pinned);
				addGroup(
					pinned.empty()
						? Tr(u"Установленные плагины"_q, u"Installed plugins"_q)
						: Tr(u"Остальные"_q, u"Other"_q),
					others);
			}
		}

		Ui::AddSkip(rightContent, 16);
		// Critical: always re-measure rightContent to scroll viewport width after dynamic rebuild
		rightContent->resizeToWidth(scroll->width());
	};

	searchField->changes() | rpl::on_next([=] {
		(*rebuildRight)();
	}, searchField->lifetime());

	Plugins().changed() | rpl::on_next([=] {
		(*syncSidebar)();
		(*rebuildRight)();
	}, box->lifetime());

	layoutRoot(root->size());
	(*syncSidebar)();
	(*rebuildRight)();
}

// Fallback Settings Section (e.g. when navigated directly from Search)
class PixelGramPluginsSection : public Section<PixelGramPluginsSection> {
public:
	PixelGramPluginsSection(
		QWidget *parent,
		not_null<Window::SessionController*> controller)
	: Section(parent, controller) {
		setupContent();
	}

	[[nodiscard]] rpl::producer<QString> title() override {
		return rpl::single(Tr(u"Плагины (Python)"_q, u"Plugins (Python)"_q));
	}

private:
	void setupContent() {
		Plugins().ensureInitialized();
		const auto content = Ui::CreateChild<Ui::VerticalLayout>(this);
		const auto pad = QMargins(style::ConvertScale(16), style::ConvertScale(12), style::ConvertScale(16), style::ConvertScale(12));

		content->add(
			object_ptr<Ui::FlatLabel>(
				content,
				Tr(u"Движок Python-плагинов PixelGram Desktop с поддержкой каталога Telegram-каналов и .plugin файлов."_q,
					u"PixelGram Desktop Python Plugins Engine with live Telegram channels catalog and .plugin support."_q),
				st::boxLabel),
			pad);

		const auto btnWrap = content->add(object_ptr<ChipsWrap>(content), pad);
		btnWrap->addChip(Ui::CreateChild<PillBtn>(
			btnWrap,
			Tr(u"Открыть менеджер плагинов"_q, u"Open Plugins Manager"_q),
			true,
			[=] { ShowPixelGramPluginsWindow(controller()); }));

		Ui::AddSkip(content, 16);
		Ui::ResizeFitChild(this, content);

		// Auto-open the wide 2-column Plugins modal when navigated here
		Ui::PostponeCall(this, [=] {
			ShowPixelGramPluginsWindow(controller());
		});
	}
};

const auto kPluginsMeta = BuildHelper({
	.id = PixelGramPluginsSection::Id(),
	.parentId = PixelGramId(),
	.title = &tr::lng_settings_advanced,
	.icon = &st::menuIconCustomize,
}, [](SectionBuilder &builder) {});

} // namespace

Type PixelGramPluginsId() {
	return PixelGramPluginsSection::Id();
}

void ShowPixelGramPluginsWindow(not_null<Window::SessionController*> controller) {
	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		BuildPluginsModalContent(box, controller);
	}));
}

} // namespace Settings
