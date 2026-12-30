/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/
#include "core/pixelgram_link_guard.h"

#include "base/weak_ptr.h"
#include "core/application.h"
#include "core/file_utilities.h"
#include "core/click_handler_types.h"
#include "settings/pixelgram_settings.h"
#include "ui/pixelgram_m3_scheme.h"
#include "ui/layers/generic_box.h"
#include "ui/vertical_list.h"
#include "ui/widgets/labels.h"
#include "ui/widgets/buttons.h"
#include "ui/toast/toast.h"
#include "ui/text/text_utilities.h"
#include "history/history_item.h"
#include "window/window_controller.h"
#include "window/window_session_controller.h"
#include "lang/lang_keys.h"
#include "styles/style_boxes.h"
#include "styles/style_layers.h"

#include <QtCore/QUrl>
#include <QtCore/QUrlQuery>
#include <QtCore/QRegularExpression>
#include <QtCore/QCryptographicHash>
#include <QtCore/QFile>
#include <QtCore/QFileInfo>
#include <QtCore/QDir>
#include <QtCore/QSaveFile>
#include <QtCore/QSet>
#include <QtCore/QJsonDocument>
#include <QtCore/QJsonObject>
#include <QtCore/QJsonArray>
#include <QtCore/QDateTime>
#include <QtCore/QTimer>
#include <QtCore/QtEndian>
#include <QtCore/QStringList>
#include <QtGui/QGuiApplication>
#include <QtGui/QClipboard>
#include <QtNetwork/QHostAddress>
#include <QtNetwork/QHostInfo>
#ifdef Q_OS_WIN
#pragma comment(lib, "dnsapi.lib")
#endif
#include <QtNetwork/QNetworkAccessManager>
#include <QtNetwork/QNetworkRequest>
#include <QtNetwork/QNetworkReply>

#include <algorithm>
#include <utility>

namespace PixelGram::LinkGuard {
namespace {

const auto kTrackerExact = std::vector<QString>{
	u"fbclid"_q, u"gclid"_q, u"gbraid"_q, u"wbraid"_q, u"dclid"_q, u"msclkid"_q,
	u"twclid"_q, u"ttclid"_q, u"igshid"_q, u"igsh"_q, u"yclid"_q, u"ysclid"_q,
	u"_openstat"_q, u"mkt_tok"_q, u"vero_id"_q, u"vero_conv"_q, u"mc_cid"_q,
	u"mc_eid"_q, u"oly_anon_id"_q, u"oly_enc_id"_q, u"hsctatracking"_q,
	u"__hssc"_q, u"__hstc"_q, u"__hsfp"_q, u"_hsenc"_q, u"_hsmi"_q,
	u"wickedid"_q, u"rb_clickid"_q, u"s_cid"_q, u"epik"_q, u"otc"_q,
	u"cvid"_q, u"erid"_q, u"ymclid"_q, u"yadclid"_q, u"_ga"_q, u"_gl"_q,
	u"mc_tc"_q, u"sc_cid"_q, u"srsltid"_q, u"cjevent"_q, u"irclickid"_q
};

const auto kTrackerPrefixes = std::vector<QString>{
	u"utm_"_q, u"pk_"_q, u"mtm_"_q, u"piwik_"_q, u"hsa_"_q,
	u"at_custom"_q, u"stm_"_q, u"matomo_"_q, u"sc_"_q
};

const auto kTrackerAggressive = std::vector<QString>{
	u"ref"_q, u"referer"_q, u"referrer"_q, u"ref_src"_q, u"ref_url"_q,
	u"si"_q, u"spm"_q, u"scm"_q, u"from"_q, u"source"_q,
	u"share_source"_q, u"share_medium"_q, u"share_plat"_q,
	u"_branch_match_id"_q, u"feature"_q, u"trk"_q, u"trkcampaign"_q
};

const auto kShorteners = std::vector<QString>{
	u"bit.ly"_q, u"tinyurl.com"_q, u"goo.gl"_q, u"t.co"_q, u"ow.ly"_q,
	u"is.gd"_q, u"buff.ly"_q, u"cutt.ly"_q, u"rb.gy"_q, u"shorturl.at"_q,
	u"clck.ru"_q, u"vk.cc"_q, u"surl.li"_q, u"u.to"_q, u"qps.ru"_q,
	u"clc.to"_q, u"gg.gg"_q, u"tiny.cc"_q, u"shorte.st"_q, u"lnkd.in"_q,
	u"s.id"_q, u"rebrand.ly"_q, u"t.ly"_q, u"short.io"_q, u"l.ead.me"_q,
	u"dfl.to"_q, u"goo.su"_q, u"clck.su"_q, u"kurl.ru"_q, u"shrturi.com"_q,
	u"tlgg.ru"_q
};

const auto kBrands = std::vector<QString>{
	u"telegram.org"_q, u"t.me"_q, u"telegram.me"_q, u"fragment.com"_q,
	u"walletbot.me"_q, u"google.com"_q, u"gmail.com"_q, u"youtube.com"_q,
	u"instagram.com"_q, u"facebook.com"_q, u"whatsapp.com"_q, u"discord.com"_q,
	u"steampowered.com"_q, u"steamcommunity.com"_q, u"github.com"_q,
	u"apple.com"_q, u"icloud.com"_q, u"microsoft.com"_q, u"office.com"_q,
	u"binance.com"_q, u"bybit.com"_q, u"metamask.io"_q, u"trustwallet.com"_q,
	u"vk.com"_q, u"ok.ru"_q, u"mail.ru"_q, u"yandex.ru"_q, u"dzen.ru"_q,
	u"avito.ru"_q, u"ozon.ru"_q, u"wildberries.ru"_q, u"sberbank.ru"_q,
	u"sbrf.ru"_q, u"tinkoff.ru"_q, u"tbank.ru"_q, u"alfabank.ru"_q,
	u"vtb.ru"_q, u"gosuslugi.ru"_q, u"nalog.gov.ru"_q, u"cdek.ru"_q,
	u"pochta.ru"_q, u"megafon.ru"_q, u"beeline.ru"_q, u"mts.ru"_q,
	u"aliexpress.ru"_q, u"citilink.ru"_q, u"dns-shop.ru"_q, u"mvideo.ru"_q,
	u"eldorado.ru"_q, u"lamoda.ru"_q, u"sportmaster.ru"_q, u"rzd.ru"_q,
	u"aeroflot.ru"_q, u"pochtabank.ru"_q, u"raiffeisen.ru"_q, u"psbank.ru"_q,
	u"gazprombank.ru"_q, u"sovcombank.ru"_q, u"yoomoney.ru"_q, u"sbermarket.ru"_q,
	u"samokat.ru"_q, u"vkusvill.ru"_q, u"rutube.ru"_q, u"twitch.tv"_q,
	u"epicgames.com"_q, u"roblox.com"_q, u"steamgifts.com"_q
};

const auto kGenericLabels = std::vector<QString>{
	u"mail"_q, u"office"_q, u"post"_q, u"link"_q, u"click"_q, u"wallet"_q
};

const auto kRiskyTld = std::vector<QString>{
	u"zip"_q, u"mov"_q, u"top"_q, u"xyz"_q, u"icu"_q, u"cfd"_q, u"sbs"_q,
	u"cyou"_q, u"click"_q, u"link"_q, u"rest"_q, u"quest"_q, u"monster"_q,
	u"bar"_q, u"beauty"_q, u"makeup"_q, u"skin"_q, u"hair"_q, u"boats"_q,
	u"autos"_q, u"lol"_q, u"gdn"_q, u"tk"_q, u"ml"_q, u"ga"_q, u"cf"_q,
	u"gq"_q, u"buzz"_q, u"cricket"_q, u"download"_q, u"loan"_q, u"party"_q,
	u"review"_q, u"science"_q, u"stream"_q, u"trade"_q, u"webcam"_q
};

const auto kBaitWords = std::vector<QString>{
	u"login"_q, u"signin"_q, u"verify"_q, u"confirm"_q, u"secure"_q,
	u"account"_q, u"update"_q, u"wallet"_q, u"seed"_q, u"recovery"_q,
	u"airdrop"_q, u"giveaway"_q, u"bonus"_q, u"promo"_q, u"gift"_q,
	u"premium-free"_q, u"nft-claim"_q, u"podarok"_q, u"vyigrysh"_q,
	u"bonus-ru"_q, u"oplata"_q, u"dostavka"_q, u"posylka"_q, u"shtraf"_q,
	u"vozvrat"_q, u"vyplata"_q, u"kompensaciya"_q, u"podtverdite"_q,
	u"razblokirovka"_q, u"verifikaciya"_q
};

const auto kDangerousExt = std::vector<QString>{
	u".apk"_q, u".exe"_q, u".msi"_q, u".scr"_q, u".bat"_q,
	u".cmd"_q, u".jar"_q, u".vbs"_q, u".vbe"_q, u".jse"_q,
	u".lnk"_q, u".ps1"_q, u".hta"_q, u".reg"_q, u".iso"_q,
	u".img"_q, u".dll"_q, u".com"_q, u".pif"_q, u".wsf"_q,
	u".chm"_q, u".cpl"_q, u".msc"_q, u".url"_q, u".scf"_q,
	u".apks"_q, u".xapk"_q
};

const auto kDangerousSchemes = std::vector<QString>{
	u"javascript"_q, u"vbscript"_q, u"data"_q, u"file"_q, u"intent"_q,
	u"content"_q, u"jar"_q, u"ms-msdt"_q, u"search-ms"_q, u"smb"_q,
	u"mhtml"_q, u"ms-officecmd"_q, u"shell"_q, u"android-app"_q,
	u"ms-settings"_q, u"ms-windows-store"_q
};

const auto kTwoLevelTld = std::vector<QString>{
	u"co.uk"_q, u"org.uk"_q, u"ac.uk"_q, u"gov.uk"_q, u"co.jp"_q,
	u"com.br"_q, u"com.au"_q, u"com.tr"_q, u"com.ua"_q, u"com.cn"_q,
	u"co.kr"_q, u"co.in"_q, u"com.mx"_q, u"gov.ru"_q, u"org.ru"_q,
	u"net.ru"_q, u"com.ru"_q, u"edu.ru"_q, u"ac.ru"_q, u"pp.ua"_q, u"in.ua"_q
};

const auto kLureWords = std::vector<QString>{
	u"shop"_q, u"store"_q, u"market"_q, u"magazin"_q, u"pay"_q, u"payment"_q,
	u"bank"_q, u"banking"_q, u"online"_q, u"official"_q, u"support"_q,
	u"help"_q, u"service"_q, u"servis"_q, u"login"_q, u"signin"_q,
	u"secure"_q, u"security"_q, u"verify"_q, u"verification"_q, u"account"_q,
	u"cabinet"_q, u"kabinet"_q, u"wallet"_q, u"claim"_q, u"gift"_q,
	u"bonus"_q, u"promo"_q, u"prize"_q, u"win"_q, u"winner"_q, u"refund"_q,
	u"update"_q, u"confirm"_q, u"center"_q, u"centre"_q, u"centr"_q,
	u"auth"_q, u"access"_q, u"recovery"_q, u"restore"_q, u"unlock"_q,
	u"oplata"_q, u"dostavka"_q, u"vyplata"_q, u"viplata"_q, u"vozvrat"_q,
	u"podarok"_q, u"vhod"_q, u"lk"_q, u"id"_q, u"app"_q, u"apk"_q,
	u"download"_q, u"mobile"_q, u"invest"_q, u"bot"_q, u"premium"_q,
	u"vip"_q, u"free"_q
};

constexpr auto kDbBaseUrl = "https://github.com/L0lopop/Link-Guard/releases/download/feeds/";
constexpr auto kDbName = "full.lgdb";
constexpr auto kDbManifestName = "manifest.json";
constexpr auto kDbFileName = "link_guard_domains.lgdb";

// Bypass cache: URLs approved by user within 15 seconds bypass interception
QMap<QString, crl::time> g_bypassList;

// RDAP age cache: domain -> (cachedTime, days)
QMap<QString, QPair<QDateTime, int>> g_ageCache;

// Global Network Manager
QNetworkAccessManager *g_networkManager = nullptr;
QTimer *g_dbTimer = nullptr;

QNetworkAccessManager *GetNetworkManager() {
	if (!g_networkManager) {
		g_networkManager = new QNetworkAccessManager(QCoreApplication::instance());
	}
	return g_networkManager;
}

QString DatabasePath() {
	return cWorkingDir() + u"tdata/"_q + kDbFileName;
}

// ------------------ Levenshtein Distance ------------------
int Levenshtein(const QString &s1, const QString &s2) {
	const int m = s1.length();
	const int n = s2.length();
	if (m == 0) return n;
	if (n == 0) return m;

	std::vector<int> v0(n + 1);
	std::vector<int> v1(n + 1);

	for (int i = 0; i <= n; ++i) v0[i] = i;

	for (int i = 0; i < m; ++i) {
		v1[0] = i + 1;
		for (int j = 0; j < n; ++j) {
			const int cost = (s1[i] == s2[j]) ? 0 : 1;
			v1[j + 1] = std::min({ v1[j] + 1, v0[j + 1] + 1, v0[j] + cost });
		}
		v0 = v1;
	}
	return v0[n];
}

// ------------------ Lookalike Letter Defusing ------------------
QChar DefuseLookalike(QChar ch) {
	const auto u = ch.unicode();
	switch (u) {
	case 0x0430: return 'a'; // а
	case 0x0431: return 'b'; // б
	case 0x0432: return 'b'; // в
	case 0x0435: return 'e'; // е
	case 0x0451: return 'e'; // ё
	case 0x043A: return 'k'; // к
	case 0x043C: return 'm'; // м
	case 0x043D: return 'h'; // н
	case 0x043E: return 'o'; // о
	case 0x0440: return 'p'; // р
	case 0x0441: return 'c'; // с
	case 0x0442: return 't'; // т
	case 0x0443: return 'y'; // у
	case 0x0445: return 'x'; // х
	case 0x0456: return 'i'; // і
	case 0x0458: return 'j'; // ј
	case 0x0455: return 's'; // ѕ
	case 0x0501: return 'd'; // ԁ
	case 0x051B: return 'q'; // ԛ
	case 0x051D: return 'w'; // ԝ
	case 0x0261: return 'g'; // ɡ
	case 0x03BF: return 'o'; // ο
	case 0x03B1: return 'a'; // α
	case 0x03BD: return 'v'; // ν
	case 0x03C1: return 'p'; // ρ
	case 0x03F2: return 'c'; // ϲ
	case 0x03C4: return 't'; // τ
	case 0x03C5: return 'u'; // υ
	default: return ch;
	}
}

QString ToLatinLookalike(const QString &text) {
	QString res;
	res.reserve(text.length());
	for (const auto &ch : text.toLower()) {
		res.append(DefuseLookalike(ch));
	}
	return res;
}

// ------------------ Binary Domain Database (LGDB) ------------------
class DomainDatabase {
public:
	explicit DomainDatabase(const QByteArray &data) {
		parse(data);
	}

	bool isValid() const {
		return _valid;
	}

	uint32 builtDay() const {
		return _builtDay;
	}

	int ageDays() const {
		const auto nowSec = QDateTime::currentSecsSinceEpoch();
		const auto nowDay = uint32(nowSec / 86400);
		return (nowDay >= _builtDay) ? int(nowDay - _builtDay) : 0;
	}

	int totalEntries() const {
		return _totalEntries;
	}

	bool contains(const QString &tag, const QString &host) const {
		auto it = _sections.find(tag);
		if (it == _sections.end()) return false;
		const auto &raw = it.value();
		if (raw.size() < 11) return false;

		const uint8 bits = static_cast<uint8>(raw[0]);
		const uint32 count = qFromBigEndian<uint32>(raw.constData() + 1);
		const uint16 block = qFromBigEndian<uint16>(raw.constData() + 5);
		const uint32 indexCount = qFromBigEndian<uint32>(raw.constData() + 7);

		if (!count || !indexCount || !block || bits == 0 || bits > 64) return false;

		const auto hash = QCryptographicHash::hash(host.toLower().toUtf8(), QCryptographicHash::Sha256);
		const uint64 digest = qFromBigEndian<uint64>(hash.constData());
		const uint64 key = (bits >= 64) ? digest : (digest >> (64 - bits));

		const int indexAt = 11;
		constexpr int kIndexEntrySize = 12;
		const qint64 dataAt64 = qint64(indexAt) + qint64(indexCount) * kIndexEntrySize;
		if (dataAt64 > raw.size() || dataAt64 < 0) return false;
		const int dataAt = int(dataAt64);

		int low = 0;
		int high = int(indexCount);
		while (low < high) {
			const int mid = (low + high) / 2;
			const int spot = indexAt + mid * kIndexEntrySize;
			const uint64 midKey = qFromBigEndian<uint64>(raw.constData() + spot);
			if (midKey <= key) {
				low = mid + 1;
			} else {
				high = mid;
			}
		}

		if (low == 0) return false;

		const int spot = indexAt + (low - 1) * kIndexEntrySize;
		uint64 value = qFromBigEndian<uint64>(raw.constData() + spot);
		const uint32 start = qFromBigEndian<uint32>(raw.constData() + spot + 8);

		if (value == key) return true;

		const qint64 position64 = qint64(dataAt) + qint64(start);
		if (position64 < dataAt || position64 > raw.size()) return false;
		int position = int(position64);
		const int limit = raw.size();
		int seen = 0;

		while (seen < block && position < limit) {
			int shift = 0;
			uint64 delta = 0;
			while (position < limit) {
				const uint8 b = static_cast<uint8>(raw[position++]);
				if (shift < 64) {
					delta |= uint64(b & 0x7F) << shift;
				}
				if (!(b & 0x80)) break;
				shift += 7;
				if (shift > 70) return false;
			}
			if (seen > 0) {
				value += delta;
				if (value == key) return true;
				if (value > key) return false;
			}
			seen++;
		}
		return false;
	}

	bool isPopular(const QString &host) const {
		return contains(u"WHIT"_q, host);
	}

	QString maliciousHit(const QString &host) const {
		const auto parts = host.split('.');
		for (int i = 0; i < parts.size() - 1; ++i) {
			const auto candidate = QStringList(parts.mid(i)).join('.');
			if (contains(u"MALW"_q, candidate)) {
				return candidate;
			}
			if (_platforms.contains(candidate)) {
				break;
			}
		}
		return QString();
	}

	int freshness(const QString &host) const {
		if (contains(u"FR10"_q, host)) return 10;
		if (contains(u"FR30"_q, host)) return 30;
		return 0;
	}

	int zoneLevel(const QString &zone) const {
		return _zones.value(zone.toLower(), 0);
	}

	const std::vector<QString> &suffixes() const {
		return _suffixes;
	}

	const std::vector<QString> &brands() const {
		return _brands;
	}

private:
	void parse(const QByteArray &blob) {
		if (blob.size() < 10 || !blob.startsWith("LGDB")) {
			return;
		}
		const uint8 version = static_cast<uint8>(blob[4]);
		if (version != 1) return;

		_builtDay = qFromBigEndian<uint32>(blob.constData() + 5);
		const uint8 count = static_cast<uint8>(blob[9]);

		int offset = 10;
		for (int i = 0; i < count; ++i) {
			if (offset + 8 > blob.size()) return;
			const auto tag = QString::fromLatin1(blob.constData() + offset, 4);
			const uint32 len = qFromBigEndian<uint32>(blob.constData() + offset + 4);
			offset += 8;
			if (len > quint32(blob.size() - offset)) return;
			_sections[tag] = blob.mid(offset, int(len));
			offset += int(len);
		}

		if (!_sections.contains(u"MALW"_q)) return;
		const auto &malw = _sections[u"MALW"_q];
		if (malw.size() >= 5) {
			_totalEntries = qFromBigEndian<uint32>(malw.constData() + 1);
		}

		auto parseLines = [&](const QString &tag) {
			std::vector<QString> lines;
			if (_sections.contains(tag)) {
				const auto str = QString::fromUtf8(_sections[tag]);
				for (const auto &line : str.split('\n', Qt::SkipEmptyParts)) {
					const auto trimmed = line.trimmed();
					if (!trimmed.isEmpty()) lines.push_back(trimmed);
				}
			}
			return lines;
		};

		for (const auto &p : parseLines(u"PLAT"_q)) _platforms.insert(p);
		_brands = parseLines(u"BRND"_q);
		_suffixes = parseLines(u"SUFX"_q);

		for (const auto &line : parseLines(u"TLDR"_q)) {
			const auto parts = line.split(' ');
			if (parts.size() == 2) {
				_zones[parts[0]] = parts[1].toInt();
			}
		}
		_valid = true;
	}

	bool _valid = false;
	uint32 _builtDay = 0;
	int _totalEntries = 0;
	QMap<QString, QByteArray> _sections;
	QSet<QString> _platforms;
	std::vector<QString> _brands;
	std::vector<QString> _suffixes;
	QMap<QString, int> _zones;
};

std::unique_ptr<DomainDatabase> g_database;

// ------------------ Registrable Domain Extraction ------------------
QString Registrable(const QString &host) {
	const auto parts = host.split('.');
	if (parts.size() < 2) return host;

	if (parts.size() >= 3) {
		const auto tail = parts[parts.size() - 2] + '.' + parts.last();
		bool isTwoLevel = false;
		for (const auto &t : kTwoLevelTld) {
			if (tail.compare(t, Qt::CaseInsensitive) == 0) {
				isTwoLevel = true;
				break;
			}
		}
		if (!isTwoLevel && g_database) {
			for (const auto &s : g_database->suffixes()) {
				if (tail.compare(s, Qt::CaseInsensitive) == 0) {
					isTwoLevel = true;
					break;
				}
			}
		}
		if (isTwoLevel) {
			return parts[parts.size() - 3] + '.' + tail;
		}
	}
	return parts[parts.size() - 2] + '.' + parts.last();
}

bool IsPrivateAddress(const QHostAddress &addr) {
	if (addr.isNull()) {
		return true;
	}
	if (addr.protocol() == QAbstractSocket::IPv4Protocol) {
		const quint32 ip = addr.toIPv4Address();
		const quint32 b0 = (ip >> 24) & 0xFF;
		const quint32 b1 = (ip >> 16) & 0xFF;
		if (b0 == 0 || b0 == 10 || b0 == 127) return true;
		if (b0 == 100 && b1 >= 64 && b1 <= 127) return true; // CGNAT
		if (b0 == 169 && b1 == 254) return true; // link-local
		if (b0 == 172 && b1 >= 16 && b1 <= 31) return true; // RFC1918
		if (b0 == 192 && b1 == 168) return true; // RFC1918
		if (b0 >= 224) return true; // multicast/reserved
		return false;
	}
	if (addr.protocol() == QAbstractSocket::IPv6Protocol) {
		const auto bytes = addr.toIPv6Address();
		auto allZero = true;
		for (int i = 0; i < 16; ++i) {
			if (bytes[i] != 0) {
				allZero = false;
				break;
			}
		}
		if (allZero) return true; // ::
		if (addr.isLoopback() || addr.isLinkLocal() || addr.isMulticast()) {
			return true;
		}
		if ((bytes[0] & 0xFE) == 0xFC) return true; // fc00::/7 ULA
		// IPv4-mapped IPv6 ::ffff:a.b.c.d
		auto isMapped = true;
		for (int i = 0; i < 10; ++i) {
			if (bytes[i] != 0) { isMapped = false; break; }
		}
		if (isMapped && bytes[10] == 0xFF && bytes[11] == 0xFF) {
			const quint32 inner = (quint32(bytes[12]) << 24)
				| (quint32(bytes[13]) << 16)
				| (quint32(bytes[14]) << 8)
				| quint32(bytes[15]);
			return IsPrivateAddress(QHostAddress(inner));
		}
		return false;
	}
	return true;
}

bool TryParseObscuredIpv4(const QString &rawHost, QHostAddress &out) {
	const auto h = rawHost.trimmed().toLower();
	const auto parts = h.split('.');
	if (parts.isEmpty() || parts.size() > 4) {
		return false;
	}
	std::vector<quint64> vals;
	vals.reserve(parts.size());
	for (const auto &p : parts) {
		if (p.isEmpty()) return false;
		bool ok = false;
		quint64 v = 0;
		if (p.startsWith(u"0x"_q)) {
			v = p.mid(2).toULongLong(&ok, 16);
		} else if (p.size() > 1 && p.startsWith('0')) {
			v = p.toULongLong(&ok, 8);
		} else {
			v = p.toULongLong(&ok, 10);
		}
		if (!ok) return false;
		vals.push_back(v);
	}
	quint64 ip = 0;
	if (vals.size() == 1) {
		if (vals[0] > 0xFFFFFFFFULL) return false;
		ip = vals[0];
	} else if (vals.size() == 2) {
		if (vals[0] > 0xFF || vals[1] > 0xFFFFFFULL) return false;
		ip = (vals[0] << 24) | vals[1];
	} else if (vals.size() == 3) {
		if (vals[0] > 0xFF || vals[1] > 0xFF || vals[2] > 0xFFFFULL) return false;
		ip = (vals[0] << 24) | (vals[1] << 16) | vals[2];
	} else {
		if (vals[0] > 0xFF || vals[1] > 0xFF || vals[2] > 0xFF || vals[3] > 0xFF) return false;
		ip = (vals[0] << 24) | (vals[1] << 16) | (vals[2] << 8) | vals[3];
	}
	out = QHostAddress(quint32(ip));
	return true;
}

bool IsPrivateIp(const QString &host) {
	auto h = host.trimmed().toLower();
	if (h.startsWith('[') && h.endsWith(']')) {
		h = h.mid(1, h.size() - 2);
	}
	if (h.isEmpty()
		|| h == u"localhost"_q
		|| h.endsWith(u".localhost"_q)
		|| h.endsWith(u".local"_q)
		|| h.endsWith(u".internal"_q)) {
		return true;
	}
	QHostAddress direct;
	if (direct.setAddress(h)) {
		return IsPrivateAddress(direct);
	}
	QHostAddress obscured;
	if (TryParseObscuredIpv4(h, obscured)) {
		return IsPrivateAddress(obscured);
	}
	return false;
}

bool IsSafeToOpenScheme(const QString &url) {
	const auto parsed = QUrl(url);
	if (!parsed.isValid() || parsed.isLocalFile()) {
		return false;
	}
	const auto scheme = parsed.scheme().toLower();
	for (const auto &bad : kDangerousSchemes) {
		if (scheme == bad) {
			return false;
		}
	}
	return (scheme == u"http"_q
		|| scheme == u"https"_q
		|| scheme == u"tg"_q
		|| scheme == u"mailto"_q);
}

QString StripInvisibleChars(const QString &input) {
	QString out;
	out.reserve(input.size());
	for (const auto &ch : input) {
		const auto u = ch.unicode();
		if (u == 0x200B || u == 0x200C || u == 0x200D || u == 0x200E || u == 0x200F
			|| (u >= 0x202A && u <= 0x202E)
			|| (u >= 0x2066 && u <= 0x2069)
			|| u == 0xFEFF) {
			continue;
		}
		out.append(ch);
	}
	return out;
}

constexpr auto kMaxAgeCacheEntries = 500;
constexpr auto kMaxManifestBytes = 1024 * 1024;
constexpr auto kMaxDatabaseBytes = 32 * 1024 * 1024;
constexpr auto kMaxWhitelistEntries = 500;

QString PluralForm(int count, const QString &one, const QString &few, const QString &many) {
	const int n = std::abs(count);
	const int tail = n % 100;
	if (tail >= 11 && tail <= 14) return many;
	const int rem = tail % 10;
	if (rem == 1) return one;
	if (rem >= 2 && rem <= 4) return few;
	return many;
}

} // namespace

RiskLevel Verdict::risk() const {
	if (flags.empty()) return RiskLevel::Info;
	auto maxLevel = RiskLevel::Info;
	for (const auto &f : flags) {
		if (int(f.level) > int(maxLevel)) {
			maxLevel = f.level;
		}
	}
	return maxLevel;
}

bool Verdict::suspicious() const {
	return int(risk()) >= int(RiskLevel::Medium);
}

// ------------------ Clean URL Implementation ------------------
QString CleanUrl(const QString &url, bool aggressive, std::vector<QString> *outRemoved) {
	// Work on the raw query string so surviving parameters keep their original
	// encoding ('+', '%20', signed '=' padding, etc). Round-tripping through
	// QUrlQuery(FullyDecoded) re-encodes them and breaks signed URLs.
	const int queryAt = url.indexOf('?');
	const int hashAt = url.indexOf('#');
	if (queryAt < 0 || queryAt == url.size() - 1) return url;
	if (hashAt >= 0 && queryAt > hashAt) return url;
	const int fragmentAt = (hashAt > queryAt) ? hashAt : -1;
	const auto prefix = url.left(queryAt);
	const auto rawQuery = (fragmentAt < 0)
		? url.mid(queryAt + 1)
		: url.mid(queryAt + 1, fragmentAt - queryAt - 1);
	const auto fragment = (fragmentAt < 0) ? QString() : url.mid(fragmentAt);
	if (rawQuery.isEmpty()) return url;

	QStringList kept;
	std::vector<QString> removed;
	const auto parts = rawQuery.split('&', Qt::KeepEmptyParts);
	for (const auto &part : parts) {
		if (part.isEmpty()) continue;
		const int eq = part.indexOf('=');
		const auto rawKey = (eq < 0) ? part : part.left(eq);
		const auto key = rawKey.contains('%')
			? QUrl::fromPercentEncoding(rawKey.toUtf8())
			: rawKey;
		const auto keyLower = key.toLower();
		bool drop = false;

		for (const auto &exact : kTrackerExact) {
			if (keyLower == exact) {
				drop = true;
				break;
			}
		}
		if (!drop) {
			for (const auto &prefixKey : kTrackerPrefixes) {
				if (keyLower.startsWith(prefixKey)) {
					drop = true;
					break;
				}
			}
		}
		if (!drop && aggressive) {
			for (const auto &aggr : kTrackerAggressive) {
				if (keyLower == aggr) {
					drop = true;
					break;
				}
			}
		}

		if (drop) {
			removed.push_back(key);
		} else {
			kept.push_back(part);
		}
	}

	if (removed.empty()) return url;
	if (outRemoved) *outRemoved = removed;

	QString result = prefix;
	if (!kept.isEmpty()) {
		result += u"?"_q + kept.join('&');
	}
	result += fragment;
	return result;
}

void CleanOutgoing(TextWithTags &textWithTags) {
	const auto &cfg = CurrentConfig();
	if (!cfg.linkGuardCleanOutgoing) return;

	static const auto kUrlRe = QRegularExpression(
		u"(?:(?:https?|ftp)://|www\\.)[^\\s<>\"']*"_q,
		QRegularExpression::CaseInsensitiveOption);

	QString text = textWithTags.text;
	int removedTotal = 0;

	struct UrlEdit {
		int oldFrom = 0;
		int oldTo = 0;
		int newFrom = 0;
		int newTo = 0;
	};
	std::vector<UrlEdit> edits;

	auto it = kUrlRe.globalMatch(text);
	QString resultText;
	resultText.reserve(text.size());
	int lastPos = 0;

	while (it.hasNext()) {
		const auto match = it.next();
		resultText.append(text.mid(lastPos, match.capturedStart() - lastPos));

		const auto originalUrl = match.captured();
		std::vector<QString> removed;
		const auto cleaned = CleanUrl(originalUrl, cfg.linkGuardAggressive, &removed);
		const int newFrom = int(resultText.size());
		resultText.append(cleaned);
		const int newTo = int(resultText.size());
		if (cleaned != originalUrl) {
			edits.push_back({ int(match.capturedStart()), int(match.capturedEnd()), newFrom, newTo });
		}
		lastPos = match.capturedEnd();
		removedTotal += int(removed.size());
	}
	resultText.append(text.mid(lastPos));

	if (removedTotal > 0 && !edits.empty()) {
		textWithTags.text = resultText;
		// Remap formatting/custom-emoji/link tag ranges onto the shortened text
		// instead of leaving them pointing at stale offsets.
		auto mapPos = [&](int pos) {
			int shift = 0;
			for (const auto &e : edits) {
				if (pos <= e.oldFrom) break;
				if (pos < e.oldTo) {
					const int newLen = e.newTo - e.newFrom;
					const int offset = pos - e.oldFrom;
					return e.newFrom + std::min(offset, newLen);
				}
				shift += (e.newTo - e.newFrom) - (e.oldTo - e.oldFrom);
			}
			return pos + shift;
		};
		const int oldSize = int(text.size());
		const int newSize = int(resultText.size());
		for (auto &tag : textWithTags.tags) {
			const int oldFrom = std::clamp(int(tag.offset), 0, oldSize);
			const int oldTo = std::clamp(int(tag.offset + tag.length), 0, oldSize);
			const int newFrom = std::clamp(mapPos(oldFrom), 0, newSize);
			const int newTo = std::clamp(mapPos(oldTo), newFrom, newSize);
			tag.offset = newFrom;
			tag.length = newTo - newFrom;
		}
		IncrementCleaned(removedTotal);
	}
}

// ------------------ Host Helpers ------------------
QString HostToUnicode(const QString &host) {
	auto result = host.trimmed().toLower();
	if (!result.contains(u"xn--"_q, Qt::CaseInsensitive)) {
		return result;
	}
	const auto ace = QUrl::toAce(result);
	if (ace.isEmpty()) return result;
	const auto decoded = QUrl::fromAce(ace).toLower();
	return decoded.isEmpty() ? result : decoded;
}

QString HostToAscii(const QString &host) {
	const auto result = host.trimmed().toLower();
	const auto ace = QUrl::toAce(result);
	return ace.isEmpty() ? result : QString::fromLatin1(ace).toLower();
}

// ------------------ Deep Link Analysis ------------------
Verdict Analyze(const QString &url, const QString &anchor) {
	Verdict verdict;
	verdict.original = url;

	const auto &cfg = CurrentConfig();
	verdict.cleaned = CleanUrl(url, cfg.linkGuardAggressive, &verdict.removedParams);

	const auto rawParsed = QUrl(url);
	const auto rawScheme = rawParsed.scheme().toLower();
	for (const auto &badScheme : kDangerousSchemes) {
		if (!rawScheme.isEmpty() && rawScheme == badScheme) {
			verdict.flags.push_back({ RiskLevel::High, Tr(
				u"Схема «%1» — это выполнение кода или открытие файла, а не сайт"_q,
				u"Scheme \"%1\" executes code or opens a local file, not a website"_q).arg(rawScheme) });
			return verdict;
		}
	}

	QUrl qurl(url.contains(u"://"_q) ? url : (u"http://"_q + url));
	const auto scheme = qurl.scheme().toLower();

	for (const auto &badScheme : kDangerousSchemes) {
		if (scheme == badScheme) {
			verdict.flags.push_back({ RiskLevel::High, Tr(
				u"Схема «%1» — это выполнение кода или открытие файла, а не сайт"_q,
				u"Scheme \"%1\" executes code or opens a local file, not a website"_q).arg(scheme) });
			return verdict;
		}
	}

	const auto rawHost = qurl.host().toLower();
	const auto host = HostToUnicode(rawHost);
	const auto asciiHost = HostToAscii(host);
	verdict.host = host;
	// Keep punycode visible only when the link itself used punycode; never
	// corrupt a Unicode host through toLatin1()/fromAce().
	verdict.displayHost = rawHost.contains(u"xn--"_q, Qt::CaseInsensitive)
		? asciiHost
		: host;

	if (host.isEmpty()) {
		verdict.flags.push_back({ RiskLevel::Medium, Tr(u"В адресе отсутствует домен"_q, u"No domain found in URL"_q) });
		return verdict;
	}

	const auto reg = Registrable(host);
	const auto shownHost = verdict.displayHost;
	const auto shownReg = Registrable(shownHost);
	const auto dbHost = asciiHost.isEmpty() ? host : asciiHost;
	const auto dbReg = Registrable(dbHost);

	// Whitelist check
	if (IsWhitelisted(host) || IsWhitelisted(reg) || IsWhitelisted(shownHost) || IsWhitelisted(shownReg)) {
		return verdict;
	}

	bool knownGood = false;
	if (g_database && g_database->isValid()) {
		const auto hit = g_database->maliciousHit(dbHost);
		if (!hit.isEmpty()) {
			if (hit == dbHost) {
				verdict.flags.push_back({ RiskLevel::High, Tr(
					u"Сайт числится в базах мошеннических ресурсов"_q,
					u"This site is listed in malicious/phishing databases"_q) });
			} else {
				verdict.flags.push_back({ RiskLevel::High, Tr(
					u"Домен %1 числится в базах мошеннических ресурсов"_q,
					u"Domain %1 is listed in malicious/phishing databases"_q).arg(hit) });
			}
		} else {
			knownGood = g_database->isPopular(dbHost) || g_database->isPopular(dbReg);
		}
	}

	// 1. Userinfo / @ check (e.g. https://t.me@evil.com)
	if (!qurl.userName().isEmpty() || !qurl.password().isEmpty()) {
		verdict.flags.push_back({ RiskLevel::High, Tr(
			u"Перед символом @ указан текст-обманка — настоящий домен здесь %1"_q,
			u"Decoy text before @ — the real domain is %1"_q).arg(host) });
	}

	// 2. Punycode check
	if (shownHost != host) {
		verdict.flags.push_back({ RiskLevel::Low, Tr(
			u"Домен записан в punycode и выглядит как «%1»"_q,
			u"Domain uses punycode and appears as \"%1\""_q).arg(shownHost) });
	}

	// 3. Mixed Unicode scripts check (Latin + Cyrillic / Greek / Armenian / etc.)
	{
		QSet<int> scripts;
		for (const auto &ch : host) {
			const auto s = ch.script();
			if (s == QChar::Script_Common || s == QChar::Script_Inherited || s == QChar::Script_Unknown) {
				continue;
			}
			scripts.insert(int(s));
		}
		if (scripts.contains(int(QChar::Script_Latin)) && scripts.size() > 1) {
			verdict.flags.push_back({ RiskLevel::High, Tr(
				u"В имени домена смешаны разные алфавиты — типичная маскировка фишинга"_q,
				u"Mixed alphabets in domain name — typical phishing spoofing"_q) });
		}
	}

	// 4. Lookalike & Typo check against brands
	const auto defused = ToLatinLookalike(host);
	const auto defusedReg = Registrable(defused);

	std::vector<QString> allBrands = kBrands;
	if (g_database && g_database->isValid()) {
		for (const auto &b : g_database->brands()) allBrands.push_back(b);
	}

	bool brandMatch = false;
	for (const auto &b : allBrands) {
		if (defusedReg == b) {
			brandMatch = true;
			break;
		}
	}

	if (defusedReg != reg && brandMatch) {
		verdict.flags.push_back({ RiskLevel::High, Tr(
			u"Домен визуально копирует известный сервис %1 с подменой букв"_q,
			u"Domain visually mimics %1 using lookalike characters"_q).arg(defusedReg) });
	} else if (!brandMatch && !knownGood) {
		// Compare only the second-level label inside the same TLD: otherwise
		// legitimate domains like apple.co / telegram.me (CC TLDs of the same
		// brand) look like one-character typos of apple.com / telegram.org.
		const auto defusedParts = defusedReg.split('.');
		const auto defusedLabel = defusedParts.first();
		const auto defusedTld = defusedParts.last();
		for (const auto &brand : allBrands) {
			const auto brandParts = brand.split('.');
			const auto brandLabel = brandParts.first();
			const auto brandTld = brandParts.last();
			if (brandTld != defusedTld) continue;
			if (brandLabel.length() < 4 || defusedLabel.length() < 4) continue;
			if (std::abs(defusedLabel.length() - brandLabel.length()) > 2) continue;
			const int dist = Levenshtein(defusedLabel, brandLabel);
			if (dist >= 1 && dist <= 2) {
				const auto unit = IsRussian()
					? PluralForm(dist, u"символ"_q, u"символа"_q, u"символов"_q)
					: (dist == 1 ? u"character"_q : u"characters"_q);
				verdict.flags.push_back({ RiskLevel::High, Tr(
					u"Домен отличается от %1 всего на %2 %3 (возможная опечатка/фишинг)"_q,
					u"Domain differs from %1 by only %2 %3 (possible typosquatting/phishing)"_q).arg(brand).arg(dist).arg(unit) });
				break;
			}
		}
	}

	// 5. Brand in subdomains (e.g. telegram.evil.com)
	if (!knownGood) {
		const auto labels = shownHost.split('.');
		for (const auto &brand : kBrands) {
			const auto head = brand.split('.').first();
			if (head.length() < 5) continue;
			for (int i = 0; i < labels.size() - 2; ++i) {
				if (labels[i].compare(head, Qt::CaseInsensitive) == 0) {
					verdict.flags.push_back({ RiskLevel::High, Tr(
						u"«%1» находится в поддомене, а настоящий сайт — %2"_q,
						u"\"%1\" is only in a subdomain; the actual site is %2"_q).arg(head).arg(reg) });
					break;
				}
			}
		}
	}

	// 6. Anchor mismatch (e.g. [t.me/durov](https://evil.com))
	if (!anchor.isEmpty()) {
		auto cleanedAnchor = StripInvisibleChars(anchor).trimmed();
		const auto slashPos = cleanedAnchor.indexOf('/');
		const auto protoPos = cleanedAnchor.indexOf(u"://"_q);
		if (protoPos >= 0) {
			cleanedAnchor = cleanedAnchor.mid(protoPos + 3);
		}
		// Strip path/query/fragment before host checks
		const auto endHostPos = cleanedAnchor.indexOf(QRegularExpression(u"[/?#]"_q));
		if (endHostPos >= 0) {
			cleanedAnchor = cleanedAnchor.left(endHostPos);
		}
		// Strip userinfo@
		const auto atPos = cleanedAnchor.lastIndexOf('@');
		if (atPos >= 0) {
			cleanedAnchor = cleanedAnchor.mid(atPos + 1);
		}
		// Strip :port
		const auto colonPos = cleanedAnchor.lastIndexOf(':');
		if (colonPos >= 0 && !cleanedAnchor.startsWith('[')) {
			cleanedAnchor = cleanedAnchor.left(colonPos);
		}
		Q_UNUSED(slashPos);
		static const auto kAnchorDomainRe = QRegularExpression(u"^([\\p{L}0-9\\-._~]+\\.[\\p{L}]{2,})$"_q, QRegularExpression::CaseInsensitiveOption | QRegularExpression::UseUnicodePropertiesOption);
		const auto match = kAnchorDomainRe.match(cleanedAnchor);
		if (match.hasMatch()) {
			const auto anchorHost = Registrable(HostToUnicode(match.captured(1)));
			const auto anchorAsciiReg = Registrable(HostToAscii(anchorHost));
			if (!anchorHost.isEmpty()
				&& anchorHost != reg
				&& anchorHost != shownReg
				&& anchorAsciiReg != dbReg
				&& anchorAsciiReg != shownReg) {
				verdict.flags.push_back({ RiskLevel::High, Tr(
					u"Текст ссылки указывает на %1, но переход ведёт на %2"_q,
					u"Link text says %1, but it actually leads to %2"_q).arg(anchorHost).arg(reg) });
			}
		}
	}

	// 7. IP Address (including obfuscated decimal/octal/hex/IPv6)
	QHostAddress parsedIp;
	const auto isIp = parsedIp.setAddress(host) || TryParseObscuredIpv4(host, parsedIp);
	if (isIp || IsPrivateIp(host)) {
		if (IsPrivateIp(host)) {
			verdict.flags.push_back({ RiskLevel::Low, Tr(
				u"Адрес находится в локальной частной сети"_q,
				u"Address points to a private local network"_q) });
		} else {
			verdict.flags.push_back({ RiskLevel::Medium, Tr(
				u"Вместо доменного имени используется прямой IP-адрес"_q,
				u"Uses a direct IP address instead of a domain name"_q) });
		}
	}

	// 8. Non-standard port
	const int port = qurl.port();
	if (port > 0 && port != 80 && port != 443) {
		verdict.flags.push_back({ RiskLevel::Low, Tr(
			u"Нестандартный порт подключения: %1"_q,
			u"Non-standard connection port: %1"_q).arg(port) });
	}

	// 9. Lure words + Brand glued (e.g. sberbank-oplata.ru)
	if (!knownGood) {
		const auto label = reg.split('.').first();
		for (const auto &brand : kBrands) {
			const auto core = brand.split('.').first();
			if (core.length() < 3 || label == core) continue;
			if (label.contains(core)) {
				for (const auto &lure : kLureWords) {
					if (label.contains(lure)) {
						verdict.flags.push_back({ RiskLevel::High, Tr(
							u"В домене используется имя «%1» с приманкой «%2»"_q,
							u"Domain combines \"%1\" with lure word \"%2\""_q).arg(core).arg(lure) });
						break;
					}
				}
			}
		}
	}

	// 10. Dangerous extensions
	const auto path = qurl.path().toLower();
	for (const auto &ext : kDangerousExt) {
		if (path.endsWith(ext)) {
			verdict.flags.push_back({ RiskLevel::High, Tr(
				u"Ссылка ведёт на исполняемый файл %1 (установка программы)"_q,
				u"Link points to an executable file %1"_q).arg(ext) });
			break;
		}
	}

	// 11. Bait words in URL path / domain
	if (!knownGood) {
		const auto fullLower = (host + path).toLower();
		QStringList foundBait;
		for (const auto &bait : kBaitWords) {
			if (fullLower.contains(bait)) {
				foundBait.push_back(bait);
				if (foundBait.size() >= 3) break;
			}
		}
		if (!foundBait.isEmpty()) {
			verdict.flags.push_back({ verdict.flags.empty() ? RiskLevel::Low : RiskLevel::Medium, Tr(
				u"В адресе обнаружены слова-приманки: %1"_q,
				u"Suspicious bait keywords found in URL: %1"_q).arg(foundBait.join(u", "_q)) });
		}
	}

	// 12. Risky TLD
	if (!knownGood) {
		const auto tld = dbHost.split('.').last().toLower();
		int level = g_database ? g_database->zoneLevel(tld) : 0;
		if (level >= 3) {
			verdict.flags.push_back({ RiskLevel::Medium, Tr(
				u"Доменная зона .%1 известна массовым размещением мошеннических сайтов"_q,
				u"Top-level domain .%1 is frequently abused for phishing"_q).arg(tld) });
		} else {
			for (const auto &risky : kRiskyTld) {
				if (tld == risky) {
					verdict.flags.push_back({ RiskLevel::Low, Tr(
						u"Доменная зона .%1 часто используется для одноразовых сайтов"_q,
						u"Top-level domain .%1 is often used for throwaway sites"_q).arg(tld) });
					break;
				}
			}
		}
	}

	// 13. Fresh registration from database
	if (g_database && !knownGood) {
		const int fresh = g_database->freshness(dbReg);
		if (fresh == 10) {
			verdict.flags.push_back({ RiskLevel::High, Tr(
				u"Домен зарегистрирован менее 10 дней назад и несёт имя известного сервиса"_q,
				u"Domain registered less than 10 days ago and mimics a known brand"_q) });
		} else if (fresh == 30) {
			verdict.flags.push_back({ RiskLevel::Medium, Tr(
				u"Домен зарегистрирован менее месяца назад и несёт имя известного сервиса"_q,
				u"Domain registered less than a month ago and mimics a known brand"_q) });
		}
	}

	// 14. Shortener check
	for (const auto &sh : kShorteners) {
		if (dbReg == sh || dbHost == sh) {
			verdict.isShortener = true;
			verdict.flags.push_back({ RiskLevel::Info, Tr(
				u"Сокращённая ссылка — реальный адрес скрыт за редиректом"_q,
				u"Shortened URL — real destination is hidden behind a redirect"_q) });
			break;
		}
	}

	return verdict;
}

// ------------------ Network Operations: Short URL Expansion & RDAP ------------------
namespace {

constexpr auto kMaxShortUrlHops = 5;
constexpr auto kNetworkTimeoutMs = 5000;
constexpr auto kDbDownloadTimeoutMs = 15000;

void FollowShortUrl(
		const QString &target,
		int hops,
		Fn<void(QString finalUrl, int hops)> callback) {
	if (hops >= kMaxShortUrlHops) {
		callback(target, hops);
		return;
	}
	const auto targetUrl = QUrl(target);
	const auto scheme = targetUrl.scheme().toLower();
	if (!targetUrl.isValid() || (scheme != u"http"_q && scheme != u"https"_q)) {
		callback(target, hops);
		return;
	}
	const auto host = targetUrl.host().toLower();
	if (host.isEmpty() || IsPrivateIp(host)) {
		callback(target, hops);
		return;
	}
	QHostInfo::lookupHost(host, GetNetworkManager(), [target, targetUrl, hops, callback](const QHostInfo &info) {
		if (info.error() != QHostInfo::NoError || info.addresses().isEmpty()) {
			callback(target, hops);
			return;
		}
		for (const auto &addr : info.addresses()) {
			if (IsPrivateAddress(addr)) {
				callback(target, hops);
				return;
			}
		}
		auto req = QNetworkRequest(targetUrl);
		req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::ManualRedirectPolicy);
		req.setTransferTimeout(kNetworkTimeoutMs);
		req.setHeader(QNetworkRequest::UserAgentHeader, u"Mozilla/5.0 (Windows NT 10.0; Win64; x64) PixelGram/LinkGuard"_q);

		auto reply = GetNetworkManager()->head(req);
		QObject::connect(reply, &QNetworkReply::finished, [reply, callback, hops, target, targetUrl] {
			reply->deleteLater();
			const auto redirect = reply->attribute(QNetworkRequest::RedirectionTargetAttribute).toUrl();
			QString next;
			if (redirect.isValid()) {
				next = targetUrl.resolved(redirect).toString();
			} else if (reply->error() == QNetworkReply::NoError) {
				const auto finalUrl = reply->url().toString();
				if (!finalUrl.isEmpty() && finalUrl != target) {
					next = finalUrl;
				}
			}
			if (next.isEmpty() || next == target) {
				callback(target, hops);
				return;
			}
			const auto nextUrl = QUrl(next);
			const auto nextScheme = nextUrl.scheme().toLower();
			if (nextScheme != u"http"_q && nextScheme != u"https"_q) {
				callback(next, hops + 1);
				return;
			}
			FollowShortUrl(next, hops + 1, callback);
		});
	});
}

void FetchRdapHttps(
		const QUrl &url,
		int hops,
		const QString &domain,
		Fn<void(std::optional<int> days)> callback) {
	if (hops >= kMaxShortUrlHops || !url.isValid()) {
		callback(std::nullopt);
		return;
	}
	if (url.scheme().toLower() != u"https"_q) {
		callback(std::nullopt);
		return;
	}
	const auto port = url.port(443);
	if (port != 443) {
		callback(std::nullopt);
		return;
	}
	const auto host = url.host().toLower();
	if (host.isEmpty() || IsPrivateIp(host)) {
		callback(std::nullopt);
		return;
	}
	QHostInfo::lookupHost(host, GetNetworkManager(), [url, hops, domain, callback](const QHostInfo &info) {
		if (info.error() != QHostInfo::NoError || info.addresses().isEmpty()) {
			callback(std::nullopt);
			return;
		}
		for (const auto &addr : info.addresses()) {
			if (IsPrivateAddress(addr)) {
				callback(std::nullopt);
				return;
			}
		}
		auto req = QNetworkRequest(url);
		req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::ManualRedirectPolicy);
		req.setTransferTimeout(kNetworkTimeoutMs);
		req.setHeader(QNetworkRequest::UserAgentHeader, u"PixelGram/LinkGuard 1.0"_q);
		req.setRawHeader("Accept", "application/rdap+json");

		auto reply = GetNetworkManager()->get(req);
		auto totalBytes = std::make_shared<qint64>(0);
		QObject::connect(reply, &QNetworkReply::readyRead, [reply, totalBytes] {
			*totalBytes += reply->bytesAvailable();
			if (*totalBytes > kMaxManifestBytes) {
				reply->abort();
			}
		});
		QObject::connect(reply, &QNetworkReply::finished, [reply, url, hops, domain, callback] {
			reply->deleteLater();
			const auto redirect = reply->attribute(QNetworkRequest::RedirectionTargetAttribute).toUrl();
			if (redirect.isValid()) {
				FetchRdapHttps(url.resolved(redirect), hops + 1, domain, callback);
				return;
			}
			if (reply->error() != QNetworkReply::NoError) {
				callback(std::nullopt);
				return;
			}
			const auto body = reply->readAll();
			if (body.size() > kMaxManifestBytes) {
				callback(std::nullopt);
				return;
			}
			const auto doc = QJsonDocument::fromJson(body);
			if (!doc.isObject()) {
				callback(std::nullopt);
				return;
			}
			const auto events = doc.object()["events"].toArray();
			for (const auto &evVal : events) {
				const auto evObj = evVal.toObject();
				if (evObj["eventAction"].toString().compare(u"registration"_q, Qt::CaseInsensitive) == 0) {
					const auto dateStr = evObj["eventDate"].toString().left(10);
					const auto born = QDate::fromString(dateStr, Qt::ISODate);
					if (born.isValid()) {
						const int days = int(born.daysTo(QDate::currentDate()));
						if (g_ageCache.size() >= kMaxAgeCacheEntries) {
							g_ageCache.clear();
						}
						g_ageCache[domain] = qMakePair(QDateTime::currentDateTime(), days);
						callback(days);
						return;
					}
				}
			}
			callback(std::nullopt);
		});
	});
}

} // namespace

void ExpandShortUrl(const QString &url, Fn<void(QString finalUrl, int hops)> callback) {
	FollowShortUrl(url, 0, std::move(callback));
}

void QueryDomainAge(const QString &domain, Fn<void(std::optional<int> days)> callback) {
	if (g_ageCache.contains(domain)) {
		const auto &entry = g_ageCache[domain];
		if (entry.first.daysTo(QDateTime::currentDateTime()) < 7) {
			callback(entry.second);
			return;
		}
	}
	if (domain.isEmpty() || IsPrivateIp(domain)) {
		callback(std::nullopt);
		return;
	}
	const auto reqUrl = QUrl(u"https://rdap.org/domain/"_q + QString::fromLatin1(QUrl::toPercentEncoding(domain)));
	FetchRdapHttps(reqUrl, 0, domain, std::move(callback));
}

// ------------------ M3 Breakdown Dialog ------------------
void ShowBreakdownDialog(Verdict verdict, not_null<Window::SessionController*> controller) {
	const auto targetUrl = verdict.finalUrl.isEmpty() ? verdict.cleaned : verdict.finalUrl;
	const auto host = Registrable(verdict.displayHost.isEmpty() ? verdict.host : verdict.displayHost);

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);

		const auto risk = verdict.risk();
		if (risk == RiskLevel::High) {
			box->setTitle(rpl::single(Tr(u"⛔ Опасная ссылка"_q, u"⛔ Dangerous link"_q)));
		} else if (risk == RiskLevel::Medium) {
			box->setTitle(rpl::single(Tr(u"⚠️ Подозрительная ссылка"_q, u"⚠️ Suspicious link"_q)));
		} else {
			box->setTitle(rpl::single(Tr(u"🔗 Разбор ссылки"_q, u"🔗 Link inspection"_q)));
		}

		auto content = box->verticalLayout();
		Ui::AddSkip(content, 4);

		auto addRow = [&](TextWithEntities text, const style::FlatLabel &st = st::defaultFlatLabel) {
			auto label = content->add(
				object_ptr<Ui::FlatLabel>(
					content,
					rpl::single(std::move(text)),
					st),
				st::boxRowPadding);
			label->setBreakEverywhere(true);
			return label;
		};

		// Domain pill
		if (!host.isEmpty()) {
			auto t = Ui::Text::Bold(Tr(u"Домен: "_q, u"Domain: "_q));
			t.append(host);
			addRow(std::move(t));
			Ui::AddSkip(content, 4);
		}

		// Destination if expanded
		if (!verdict.finalUrl.isEmpty() && verdict.finalUrl != verdict.cleaned) {
			auto t = Ui::Text::Bold(Tr(u"Ведёт на: "_q, u"Redirects to: "_q));
			t.append(verdict.finalUrl);
			addRow(std::move(t));
			Ui::AddSkip(content, 4);
		}

		// Removed trackers count
		if (!verdict.removedParams.empty()) {
			const int count = int(verdict.removedParams.size());
			const auto unit = IsRussian()
				? PluralForm(count, u"метка"_q, u"метки"_q, u"меток"_q)
				: (count == 1 ? u"tracker"_q : u"trackers"_q);
			auto t = Ui::Text::Bold(Tr(u"Убрано меток: "_q, u"Trackers stripped: "_q));
			t.append(u"%1 %2"_q.arg(count).arg(unit));
			addRow(std::move(t));
			Ui::AddSkip(content, 4);
		}

		// Age if available
		if (verdict.ageDays.has_value()) {
			const int days = *verdict.ageDays;
			const auto ageText = (days < 1)
				? Tr(u"меньше суток"_q, u"less than a day"_q)
				: (days < 30)
				? u"%1 %2"_q.arg(days).arg(IsRussian()
					? PluralForm(days, u"день"_q, u"дня"_q, u"дней"_q)
					: (days == 1 ? u"day"_q : u"days"_q))
				: u"%1 %2"_q.arg(days / 30).arg(IsRussian()
					? PluralForm(days / 30, u"месяц"_q, u"месяца"_q, u"месяцев"_q)
					: ((days / 30) == 1 ? u"month"_q : u"months"_q));
			auto t = Ui::Text::Bold(Tr(u"Возраст домена: "_q, u"Domain age: "_q));
			t.append(ageText);
			addRow(std::move(t));
			Ui::AddSkip(content, 4);
		}

		// Warnings list
		if (!verdict.flags.empty()) {
			Ui::AddDivider(content);
			Ui::AddSkip(content, 6);
			for (const auto &flag : verdict.flags) {
				const auto icon = (flag.level == RiskLevel::High)
					? u"⛔ "_q
					: (flag.level == RiskLevel::Medium)
					? u"⚠️ "_q
					: u"• "_q;
				addRow(Ui::Text::WithEntities(icon + flag.text));
				Ui::AddSkip(content, 2);
			}
			Ui::AddSkip(content, 6);
			Ui::AddDivider(content);
		}

		// Full URL preview
		Ui::AddSkip(content, 6);
		const auto urlText = targetUrl.length() > 200 ? (targetUrl.left(200) + u"…"_q) : targetUrl;
		auto urlLabel = addRow(Ui::Text::WithEntities(urlText), st::boxLabel);
		urlLabel->setTextColorOverride(st::windowSubTextFg->c);
		Ui::AddSkip(content, 8);

		// Buttons: Open, Trust, Cancel
		const auto safeToOpen = IsSafeToOpenScheme(targetUrl);
		box->addButton(rpl::single(safeToOpen
			? Tr(u"Открыть"_q, u"Open"_q)
			: Tr(u"Заблокировано"_q, u"Blocked"_q)), [=] {
			box->closeBox();
			if (!IsSafeToOpenScheme(targetUrl)) {
				if (controller) {
					controller->showToast(Tr(
						u"Открытие опасной ссылки заблокировано"_q,
						u"Opening dangerous link was blocked"_q));
				}
				return;
			}
			g_bypassList[targetUrl] = crl::now();
			g_bypassList[verdict.original] = crl::now();
			if (!verdict.removedParams.empty()) {
				IncrementCleaned(int(verdict.removedParams.size()));
			}
			File::OpenUrlWithOwnAutoLogin(targetUrl);
		});

		if (!host.isEmpty() && safeToOpen) {
			box->addButton(rpl::single(Tr(u"Доверять"_q, u"Trust"_q)), [=] {
				box->closeBox();
				AddWhitelistDomain(host);
				g_bypassList[targetUrl] = crl::now();
				File::OpenUrlWithOwnAutoLogin(targetUrl);
				if (controller) {
					controller->showToast(Tr(
						u"%1 добавлен в исключения"_q,
						u"%1 added to trusted list"_q).arg(host));
				}
			});
		}

		box->addButton(rpl::single(Tr(u"Отмена"_q, u"Cancel"_q)), [=] {
			box->closeBox();
		});
	}));
}

// ------------------ URL Click Handler Interception ------------------
bool IsBypassed(const QString &url) {
	const auto now = crl::now();
	for (auto it = g_bypassList.begin(); it != g_bypassList.end();) {
		if (now - it.value() > 15000) {
			it = g_bypassList.erase(it);
		} else {
			++it;
		}
	}
	return g_bypassList.contains(url);
}

bool HandleUrlClick(
		const QString &url,
		const QVariant &context,
		std::shared_ptr<Ui::Show> show,
		const QString &anchor) {
	const auto &cfg = CurrentConfig();
	if (!cfg.linkGuardCheckEnabled) {
		return false;
	}

	if (IsBypassed(url)) {
		return false;
	}

	const auto my = context.value<ClickHandlerContext>();
	const auto controller = my.sessionWindow.get()
		? my.sessionWindow.get()
		: Core::App().activePrimaryWindow()
		? Core::App().activePrimaryWindow()->sessionController()
		: nullptr;

	auto verdict = Analyze(url, anchor);

	const bool isSuspiciousOrDangerous = verdict.suspicious();
	const bool modeAlways = (cfg.linkGuardShowMode == 1);
	const bool hasFlags = !verdict.flags.empty();

	const bool worthShowing = modeAlways || isSuspiciousOrDangerous || (hasFlags && verdict.risk() != RiskLevel::Info);
	const bool needsDialog = worthShowing || (verdict.isShortener && cfg.linkGuardExpandShort);

	if (!needsDialog) {
		if (cfg.linkGuardCleanOnOpen && verdict.cleaned != url) {
			g_bypassList[verdict.cleaned] = crl::now();
			g_bypassList[url] = crl::now();
			const int removed = int(verdict.removedParams.size());
			IncrementCleaned(removed);
			if (removed > 0 && controller) {
				controller->showToast(Tr(
					u"Убрано меток слежения: %1"_q,
					u"Tracking parameters removed: %1"_q).arg(removed));
			}
			File::OpenUrlWithOwnAutoLogin(verdict.cleaned);
			return true;
		}
		return false;
	}

	if (!controller) {
		// Fail closed: consume the click instead of silently opening a URL we
		// wanted to warn about when no window can show the warning.
		if (isSuspiciousOrDangerous) {
			IncrementWarned();
		}
		return true;
	}

	if (isSuspiciousOrDangerous) {
		IncrementWarned();
	}

	const auto guard = base::make_weak(controller);
	const bool expandShort = verdict.isShortener && cfg.linkGuardExpandShort;
	const bool checkAge = cfg.linkGuardCheckAge && !verdict.flags.empty();

	auto showIfAlive = [guard](Verdict &v) {
		if (const auto strong = guard.get()) {
			ShowBreakdownDialog(v, not_null<Window::SessionController*>(strong));
		}
	};

	if (expandShort) {
		ExpandShortUrl(verdict.cleaned, [=](QString finalUrl, int hops) mutable {
			if (!finalUrl.isEmpty() && finalUrl != verdict.cleaned) {
				verdict.finalUrl = finalUrl;
				auto inner = Analyze(finalUrl);
				for (const auto &f : inner.flags) {
					verdict.flags.push_back(f);
				}
				if (hops > 0) {
					verdict.flags.push_back({ RiskLevel::Info, Tr(
						u"Редиректов по пути: %1"_q,
						u"Redirect hops: %1"_q).arg(hops) });
				}
			}
			if (checkAge) {
				const auto target = verdict.finalUrl.isEmpty() ? verdict.cleaned : verdict.finalUrl;
				const auto domain = Registrable(HostToAscii(HostToUnicode(QUrl(target).host())));
				QueryDomainAge(domain, [=](std::optional<int> ageDays) mutable {
					verdict.ageDays = ageDays;
					if (ageDays.has_value() && *ageDays <= 30) {
						verdict.flags.push_back({ RiskLevel::High, Tr(
							u"Домену всего %1 дн. — свежая регистрация!"_q,
							u"Domain is only %1 days old — newly registered"_q).arg(*ageDays) });
					}
					showIfAlive(verdict);
				});
			} else {
				showIfAlive(verdict);
			}
		});
		return true;
	} else if (checkAge) {
		const auto domain = Registrable(HostToAscii(HostToUnicode(QUrl(verdict.cleaned).host())));
		QueryDomainAge(domain, [=](std::optional<int> ageDays) mutable {
			verdict.ageDays = ageDays;
			if (ageDays.has_value() && *ageDays <= 30) {
				verdict.flags.push_back({ RiskLevel::High, Tr(
					u"Домену всего %1 дн. — свежая регистрация!"_q,
					u"Domain is only %1 days old — newly registered"_q).arg(*ageDays) });
			}
			showIfAlive(verdict);
		});
		return true;
	}

	ShowBreakdownDialog(verdict, controller);
	return true;
}

// ------------------ Context Menu Helpers ------------------
std::vector<QString> ExtractUrls(not_null<HistoryItem*> item) {
	std::vector<QString> urls;
	const auto textWithEntities = item->originalText();
	for (const auto &entity : textWithEntities.entities) {
		if (entity.type() == EntityType::CustomUrl) {
			urls.push_back(entity.data());
		} else if (entity.type() == EntityType::Url) {
			urls.push_back(textWithEntities.text.mid(entity.offset(), entity.length()));
		}
	}

	static const auto kUrlRe = QRegularExpression(
		u"(?:(?:https?|ftp)://|www\\.)[^\\s<>\"']*"_q,
		QRegularExpression::CaseInsensitiveOption);
	auto matchIt = kUrlRe.globalMatch(textWithEntities.text);
	while (matchIt.hasNext()) {
		const auto url = matchIt.next().captured();
		bool exists = false;
		for (const auto &u : urls) {
			if (u == url) { exists = true; break; }
		}
		if (!exists) urls.push_back(url);
	}
	return urls;
}

void ShowReportBox(
		not_null<Window::SessionController*> controller,
		const std::vector<QString> &urls) {
	if (urls.empty()) {
		controller->showToast(Tr(u"Ссылок в сообщении нет"_q, u"No links in this message"_q));
		return;
	}

	controller->show(Box([=](not_null<Ui::GenericBox*> box) {
		box->setWidth(st::boxWideWidth);
		box->setTitle(rpl::single(Tr(u"Проверка ссылок (%1)"_q, u"Link check (%1)"_q).arg(urls.size())));

		auto content = box->verticalLayout();
		for (size_t i = 0; i < urls.size() && i < 10; ++i) {
			const auto verdict = Analyze(urls[i]);
			const auto risk = verdict.risk();
			const auto icon = (risk == RiskLevel::High) ? u"⛔ "_q : (risk == RiskLevel::Medium) ? u"⚠️ "_q : u"✓ "_q;

			Ui::AddSkip(content, 4);
			auto titleLabel = content->add(object_ptr<Ui::FlatLabel>(
				content,
				icon + (verdict.displayHost.isEmpty() ? verdict.host : verdict.displayHost),
				st::boxTitle), st::boxRowPadding);
			titleLabel->setBreakEverywhere(true);

			if (!verdict.flags.empty()) {
				for (const auto &f : verdict.flags) {
					auto flagLabel = content->add(object_ptr<Ui::FlatLabel>(
						content,
						u"  • "_q + f.text,
						st::defaultFlatLabel), st::boxRowPadding);
					flagLabel->setBreakEverywhere(true);
				}
			} else {
				auto okLabel = content->add(object_ptr<Ui::FlatLabel>(
					content,
					Tr(u"  • Угроз не обнаружено"_q, u"  • No threats detected"_q),
					st::boxLabel), st::boxRowPadding);
				okLabel->setBreakEverywhere(true);
			}
			Ui::AddSkip(content, 4);
			Ui::AddDivider(content);
		}

		box->addButton(rpl::single(Tr(u"Понятно"_q, u"Got it"_q)), [=] {
			box->closeBox();
		});
	}));
}

void CopyCleanUrls(
		not_null<Window::SessionController*> controller,
		const std::vector<QString> &urls) {
	if (urls.empty()) {
		controller->showToast(Tr(u"Ссылок в сообщении нет"_q, u"No links in this message"_q));
		return;
	}

	const auto &cfg = CurrentConfig();
	QStringList cleanList;
	int totalRemoved = 0;

	for (const auto &u : urls) {
		std::vector<QString> removed;
		cleanList.push_back(CleanUrl(u, cfg.linkGuardAggressive, &removed));
		totalRemoved += int(removed.size());
	}

	QGuiApplication::clipboard()->setText(cleanList.join('\n'));
	if (totalRemoved > 0) {
		IncrementCleaned(totalRemoved);
		controller->showToast(Tr(
			u"Скопировано без трекеров (убрано %1 меток)"_q,
			u"Copied without trackers (%1 removed)"_q).arg(totalRemoved));
	} else {
		controller->showToast(Tr(
			u"Ссылки скопированы (трекеров не найдено)"_q,
			u"Links copied (no trackers found)"_q));
	}
}

// ------------------ Whitelist ------------------
void AddWhitelistDomain(const QString &domain) {
	const auto normalized = Registrable(domain.trimmed().toLower());
	if (normalized.isEmpty() || normalized.size() > 253) return;

	auto &cfg = ModifyConfig();
	if (int(cfg.linkGuardWhitelist.size()) >= kMaxWhitelistEntries) {
		return;
	}
	for (const auto &d : cfg.linkGuardWhitelist) {
		if (d == normalized) return;
	}
	cfg.linkGuardWhitelist.push_back(normalized);
	SaveConfig();
}

void RemoveWhitelistDomain(const QString &domain) {
	auto &cfg = ModifyConfig();
	auto it = std::remove(cfg.linkGuardWhitelist.begin(), cfg.linkGuardWhitelist.end(), domain.trimmed().toLower());
	if (it != cfg.linkGuardWhitelist.end()) {
		cfg.linkGuardWhitelist.erase(it, cfg.linkGuardWhitelist.end());
		SaveConfig();
	}
}

bool IsWhitelisted(const QString &host) {
	const auto &cfg = CurrentConfig();
	const auto reg = Registrable(host.toLower());
	for (const auto &d : cfg.linkGuardWhitelist) {
		if (d == host || d == reg) return true;
	}
	return false;
}

std::vector<QString> Whitelist() {
	return CurrentConfig().linkGuardWhitelist;
}

// ------------------ Database Management & Background Fetch ------------------
void InitDatabase() {
	const auto path = DatabasePath();
	QFile f(path);
	if (f.open(QIODevice::ReadOnly)) {
		g_database = std::make_unique<DomainDatabase>(f.readAll());
	}

	if (!g_dbTimer) {
		g_dbTimer = new QTimer(QCoreApplication::instance());
		QObject::connect(g_dbTimer, &QTimer::timeout, [] {
			RefreshDatabase(false);
		});
		g_dbTimer->start(3 * 3600 * 1000); // Check every 3 hours
	}

	// Trigger initial background refresh check
	RefreshDatabase(false);
}

void RefreshDatabase(bool manual, Fn<void(bool success, int entries)> callback) {
	const auto &cfg = CurrentConfig();
	if (!cfg.linkGuardUseDatabase && !manual) {
		if (callback) callback(false, 0);
		return;
	}

	const auto manifestUrl = QString(kDbBaseUrl) + kDbManifestName;
	auto req = QNetworkRequest(QUrl(manifestUrl));
	req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
	req.setTransferTimeout(kDbDownloadTimeoutMs);
	req.setHeader(QNetworkRequest::UserAgentHeader, u"PixelGram/LinkGuard 1.0"_q);

	auto reply = GetNetworkManager()->get(req);
	auto manifestBytes = std::make_shared<qint64>(0);
	QObject::connect(reply, &QNetworkReply::readyRead, [reply, manifestBytes] {
		*manifestBytes += reply->bytesAvailable();
		if (*manifestBytes > kMaxManifestBytes) {
			reply->abort();
		}
	});
	QObject::connect(reply, &QNetworkReply::finished, [reply, manual, callback] {
		reply->deleteLater();
		if (reply->error() != QNetworkReply::NoError
			|| reply->url().scheme().toLower() != u"https"_q) {
			if (callback) callback(false, 0);
			return;
		}
		const auto manifestBody = reply->readAll();
		if (manifestBody.size() > kMaxManifestBytes) {
			if (callback) callback(false, 0);
			return;
		}
		const auto doc = QJsonDocument::fromJson(manifestBody);
		if (!doc.isObject()) {
			if (callback) callback(false, 0);
			return;
		}

		const auto builtStamp = doc.object()["built"].toString();
		auto &cfg = ModifyConfig();
		cfg.linkGuardDbCheckedAt = QDateTime::currentSecsSinceEpoch();

		if (!manual && !builtStamp.isEmpty() && builtStamp == cfg.linkGuardDbBuilt && g_database && g_database->isValid()) {
			SaveConfig();
			if (callback) callback(true, g_database->totalEntries());
			return;
		}

		// Download full.lgdb
		const auto dbUrl = QString(kDbBaseUrl) + kDbName;
		auto dbReq = QNetworkRequest(QUrl(dbUrl));
		dbReq.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
		dbReq.setTransferTimeout(kDbDownloadTimeoutMs);
		dbReq.setHeader(QNetworkRequest::UserAgentHeader, u"PixelGram/LinkGuard 1.0"_q);

		auto dbReply = GetNetworkManager()->get(dbReq);
		auto dbBytes = std::make_shared<qint64>(0);
		QObject::connect(dbReply, &QNetworkReply::readyRead, [dbReply, dbBytes] {
			*dbBytes += dbReply->bytesAvailable();
			if (*dbBytes > kMaxDatabaseBytes) {
				dbReply->abort();
			}
		});
		QObject::connect(dbReply, &QNetworkReply::finished, [dbReply, builtStamp, callback] {
			dbReply->deleteLater();
			if (dbReply->error() != QNetworkReply::NoError
				|| dbReply->url().scheme().toLower() != u"https"_q) {
				if (callback) callback(false, 0);
				return;
			}

			const auto content = dbReply->readAll();
			if (content.isEmpty() || content.size() > kMaxDatabaseBytes) {
				if (callback) callback(false, 0);
				return;
			}
			auto newDb = std::make_unique<DomainDatabase>(content);
			if (!newDb->isValid()) {
				if (callback) callback(false, 0);
				return;
			}

			const int total = newDb->totalEntries();
			g_database = std::move(newDb);

			const auto path = DatabasePath();
			QDir().mkpath(QFileInfo(path).absolutePath());
			QSaveFile f(path);
			if (f.open(QIODevice::WriteOnly)) {
				if (f.write(content) == content.size()) {
					f.commit();
				}
			}

			auto &cfg = ModifyConfig();
			cfg.linkGuardDbBuilt = builtStamp;
			cfg.linkGuardDbEntries = total;
			SaveConfig();

			if (callback) callback(true, total);
		});
	});
}

QString DatabaseStatus(bool full) {
	if (!CurrentConfig().linkGuardUseDatabase) {
		return Tr(u"База выключена в настройках"_q, u"Database disabled in settings"_q);
	}
	if (!g_database || !g_database->isValid()) {
		return Tr(u"База ещё не загружена"_q, u"Database not downloaded yet"_q);
	}
	const int total = g_database->totalEntries();
	const int days = g_database->ageDays();
	const auto ageText = (days < 1)
		? Tr(u"сегодня"_q, u"today"_q)
		: Tr(u"%1 дн. назад"_q, u"%1 d ago"_q).arg(days);

	if (full) {
		return Tr(u"В базе %1 записей, обновлена %2"_q, u"%1 entries in database, updated %2"_q).arg(total).arg(ageText);
	}
	return Tr(u"%1 записей · %2"_q, u"%1 entries · %2"_q).arg(total).arg(ageText);
}

// ------------------ Statistics ------------------
void ResetStats() {
	auto &cfg = ModifyConfig();
	cfg.linkGuardStatsCleaned = 0;
	cfg.linkGuardStatsWarned = 0;
	SaveConfig();
}

void IncrementCleaned(int count) {
	if (count <= 0) return;
	auto &cfg = ModifyConfig();
	cfg.linkGuardStatsCleaned += count;
	SaveConfig();
}

void IncrementWarned() {
	auto &cfg = ModifyConfig();
	cfg.linkGuardStatsWarned += 1;
	SaveConfig();
}

} // namespace PixelGram::LinkGuard
