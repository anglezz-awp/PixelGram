/*
This file is part of Telegram Desktop,
the official desktop application for the Telegram messaging service.

For license and copyright information please follow this link:
https://github.com/telegramdesktop/tdesktop/blob/master/LEGAL
*/

#pragma once

#include <QtCore/QByteArray>
#include <QtCore/QTimer>
#include <QtNetwork/QSslSocket>

#include <functional>

namespace Core {

class WebSocketClient final : public QObject {
public:
	explicit WebSocketClient(QObject *parent = nullptr);
	~WebSocketClient();

	void connectTo(
		const QString &host,
		int port,
		const QString &requestTarget,
		const QString &subprotocol,
		bool secure = true,
		int handshakeTimeoutMs = kHandshakeTimeoutMs);
	void sendText(const QByteArray &message);
	void sendBinary(const QByteArray &message);
	void close();

	std::function<void()> onConnected;
	std::function<void(QByteArray)> onText;
	std::function<void(QByteArray)> onBinary;
	std::function<void()> onClosed;
	std::function<void()> onActivity;
	std::function<void(QString)> onError;
	[[nodiscard]] QString errorString() const { return _lastError; }
	[[nodiscard]] QString lastRequest() const { return _lastRequest; }

private:
	void onSocketConnected();
	void onReadyRead();
	void sendUpgradeRequest();
	[[nodiscard]] bool readUpgradeResponse();
	[[nodiscard]] bool parseFrames();
	void writeFrame(const QByteArray &payload, quint8 opcode);
	void fail(const QString &reason = QString());

	enum class State {
		Idle,
		Connecting,
		WaitingUpgrade,
		Connected,
		Closed,
	};

	static constexpr int kMaxIncomingBytes = 4 * 1024 * 1024;
	static constexpr int kHandshakeTimeoutMs = 15000;

	QSslSocket _socket;
	QTimer _handshakeTimer;
	QString _host;
	QString _target;
	QString _subprotocol;
	QString _lastError;
	QString _lastRequest;
	QByteArray _key;
	QByteArray _incoming;
	State _state = State::Idle;
	int _port = 0;
	bool _secure = true;
	bool _failed = false;

};

} // namespace Core
