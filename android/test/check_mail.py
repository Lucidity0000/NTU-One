"""Exercise the shipped client code with a synthetic inbox and a loopback-only TLS mail server."""
import base64
from email import policy
from email.message import EmailMessage
from email.parser import BytesParser
import os
from pathlib import Path
import re
import socketserver
import ssl
import subprocess
import sys
import tempfile
import threading

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "android/src/app/ntucool/companion/MailClient.java"
DEPS = Path(os.getenv("NTU_MAIL_LIBS",ROOT / "android/build/mail"))
PARSER = ROOT / "android/build/records/jsoup-1.18.3.jar"
LIBS = os.pathsep.join(map(str, [DEPS / "android-mail.jar", DEPS / "android-activation.jar", PARSER]))
TEST = ROOT / "android/test/MailClientTest.java"
subprocess.run(["bash", "android/mail-deps.sh"], cwd=ROOT, check=True)
subprocess.run(["bash", "android/records-deps.sh"], cwd=ROOT, check=True)


def fixture(ordinal):
    mail = EmailMessage(policy=policy.SMTP)
    mail["From"] = "Lab Team <team@example.org>"
    mail["Reply-To"] = "office@example.org"
    mail["To"] = "fixture@example.org"
    mail["Message-ID"] = f"<test-{ordinal}@example.org>"
    mail["Date"] = "Tue, 29 Dec 2026 17:12:00 +0800"
    mail["Subject"] = "台大課程" if ordinal == 17 else f"Notice {ordinal}"
    mail.set_content("第一行\n.Thank you!\n", cte="base64")
    mail.add_alternative('<p>Calendar</p><img src="https://example.invalid/pixel">',subtype="html")
    content = b"not displayed" if ordinal != 15 else b"large attachment" * 1000
    mail.add_attachment(content,maintype="application",subtype="octet-stream",filename="private.bin")
    return mail.as_bytes()


# More than one batch. Message 16 advertises a body too large for a full download.
messages = {i: fixture(i) for i in range(1, 18)}
sizes = {i: len(data) for i, data in messages.items()}
sizes[16] = 8 * 1024 * 1024
received = []
uncertain = []
reads = []
tops = []
sessions = []
scenarios = {name: [] for name in ("delta", "uidless", "single", "priority", "large", "home")}
errors = []


class TLSBox(socketserver.ThreadingTCPServer):
    daemon_threads = True

    def get_request(self):
        sock, address = super().get_request()
        sock.settimeout(15)
        return self.ctx.wrap_socket(sock, server_side=True),address

    def handle_error(self, request, address):
        errors.append(str(sys.exc_info()[1]))


class Service(socketserver.StreamRequestHandler):
    def line(self, text):
        self.wfile.write(text.encode("ascii")+b"\r\n")

    def read(self):
        return self.rfile.readline(240000).rstrip(b"\r\n")

    def handle(self):
        if self.server.pop:
            self.pop()
        else:
            self.smtp()

    def pop(self):
        commands = []
        sessions.append(commands)
        indices = {i: i for i in messages}
        account = ""
        self.line("+OK test server ready")
        admitted = False
        while raw := self.read():
            cmd,*args = raw.decode().split(" ")
            if admitted:
                commands.append(cmd if cmd != "UIDL" or not args else "UIDL one")
            if cmd == "CAPA":
                self.line("+OK\r\nUSER\r\nTOP\r\nUIDL\r\n.")
            elif cmd == "USER":
                account, = args
                assert account in ("fixture", "second") or account in scenarios
                if account in scenarios:
                    scenarios[account].append(commands)
                    if account == "large":
                        # Only the latest page should be requested. Keep each UID unique.
                        indices = {i: 1 + (i - 1985) % 17 for i in range(1, 2002)}
                    elif account != "priority":
                        changed = account == "delta" and len(scenarios[account]) == 2
                        logical = [14, 15, 16, 17, 10] if changed else [13, 14, 15, 16, 17]
                        indices = dict(enumerate(logical, 1))
                self.line("+OK")
            elif cmd == "PASS":
                admitted = args == ["test-only"]
                self.line("+OK" if admitted else "-ERR authentication failed")
                if not admitted:
                    return
            elif cmd == "QUIT":
                self.line("+OK")
                return
            elif admitted and cmd in ("STAT","NOOP"):
                self.line(f"+OK {len(indices)} {sum(sizes[i] for i in indices.values())}")
            elif admitted and cmd == "UIDL":
                if account == "large":
                    assert args, "A large mailbox must not fetch the entire UID list"
                    self.line(f"+OK {args[0]} large-uid-{args[0]}")
                elif account == "uidless" or (account == "single" and not args):
                    self.line("-ERR no UID list")
                elif args:
                    i = int(args[0])
                    self.line(f"+OK {i} fake-uid-{indices[i]}")
                else:
                    self.line("+OK")
                    for i, logical in indices.items():
                        self.line(f"{i} fake-uid-{logical}")
                    self.line(".")
            elif admitted and cmd in ("TOP","RETR","LIST"):
                i = int(args[0])
                data = messages[indices[i]]
                reads.append((cmd,i))
                if cmd == "LIST":
                    self.line(f"+OK {i} {sizes[indices[i]]}")
                else:
                    if cmd == "TOP":
                        lines = int(args[1])
                        assert lines in (0, 32)
                        if account == "home" and len(scenarios[account]) == 1:
                            assert lines == 0, "Home must never fetch a body prefix"
                        tops.append((i, lines))
                        if indices[i] == 2 and lines:
                            self.line("-ERR headers only")
                            continue
                        header, body = data.split(b"\r\n\r\n", 1)
                        data = header + b"\r\n\r\n" + b"".join(body.splitlines(True)[:lines])
                        if indices[i] == 15:
                            assert len(data) < 4096
                    self.line(f"+OK {len(data)} octets")
                    self.wfile.write(data.replace(b"\r\n.",b"\r\n..")+b".\r\n")
            else:
                raise ValueError("unexpected command or non-read-only access")

    def smtp(self):
        self.line("220 localhost fake service")
        disconnect = False
        admitted = False
        while raw := self.read():
            cmd,*args = raw.decode().split(" ")
            if cmd == "EHLO":
                self.line("250-localhost\r\n250-AUTH PLAIN LOGIN\r\n250 HELP")
            elif cmd == "AUTH" and args[0] == "PLAIN":
                args = base64.b64decode(args[1]).split(b"\0")
                assert args[-2:] == [b"fixture",b"test-only"]
                admitted = True
                self.line("235 2.7.0 OK")
            elif admitted and cmd == "RCPT" and "rejected@example.org" in raw.decode():
                self.line("550 unknown test recipient")
            elif admitted and cmd == "RCPT" and "uncertain@example.org" in raw.decode():
                disconnect = True
                self.line("250 OK")
            elif admitted and cmd in ("MAIL","RCPT","RSET"):
                self.line("250 OK")
            elif admitted and cmd == "DATA":
                self.line("354 ready")
                data = []
                while True:
                    raw = self.rfile.readline(240000)
                    assert raw
                    if raw == b".\r\n":
                        break
                    data.append(raw[1:] if raw.startswith(b"..") else raw)
                parsed = BytesParser(policy=policy.default).parsebytes(b"".join(data))
                if disconnect:
                    uncertain.append(parsed)
                    return
                received.append(parsed)
                self.line("250 accepted for local test")
            elif cmd == "QUIT":
                self.line("221 Bye")
                return
            else:
                raise ValueError("unexpected SMTP test command")


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True, timeout=80)


def compile_client(folder, source):
    run("java","-m","jdk.compiler/com.sun.tools.javac.Main","-d",folder,"-encoding","UTF-8","-classpath",LIBS,
        source,SOURCE.with_name("MailFolders.java"),SOURCE.with_name("MailLink.java"),SOURCE.with_name("MailFile.java"),TEST)


with tempfile.TemporaryDirectory() as root:
    temp=Path(root)
    classpath = str(temp)+os.pathsep+LIBS
    main = "app.ntucool.companion.MailClientTest"
    compile_client(temp,SOURCE)
    run("java","-Xmx128m","-cp",classpath,main)
    if "--unit" in sys.argv:
        sys.exit(0)
    cert, key, trust = temp / "cert.pem",temp / "key.pem",temp / "local.p12"
    run("openssl","req","-new","-newkey","rsa:2048","-quiet","-x509","-nodes","-days","1","-subj",
        "/CN=localhost","-addext","subjectAltName=DNS:localhost","-out",cert,"-keyout",key)
    run("keytool","-importcert","-noprompt","-file",cert,"-keystore",trust,"-storepass","local-test")
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(cert,key)
    with TLSBox(("127.0.0.1",0),Service) as mailbox,TLSBox(("127.0.0.1",0),Service) as smtp:
        for box in [mailbox,smtp]:
            box.ctx,box.pop=ctx,box is mailbox
            threading.Thread(target=box.serve_forever,daemon=True).start()
        # Substitute only endpoint constants in a temporary JVM build. There are no test routes in the APK.
        pop_port,smtp_port=mailbox.server_address[1],smtp.server_address[1]
        code=SOURCE.read_text().replace('msa.ntu.edu.tw','localhost').replace('ccms.ntu.edu.tw','127.0.0.1').replace('smtps.ntu.edu.tw','localhost')
        for name,port in [('RECEIVE_PORT',pop_port),('SEND_PORT',smtp_port)]:
            code, edits = re.subn(name+r"\s*=\s*\d+", name+"="+str(port),code)
            assert edits == 1
        java=temp/"MailClient.java"
        java.write_text(code)
        compile_client(temp,java)
        run("java","-Xmx128m","-Djava.net.preferIPv4Stack=true","-Djavax.net.ssl.trustStore="+str(trust),
            "-Djavax.net.ssl.trustStorePassword=local-test","-cp",classpath,main,"local",str(temp/"folders"))
        for box in [mailbox,smtp]:
            box.shutdown()
        assert not errors,errors
        assert len(received)==2
        assert len(uncertain)==1 and uncertain[0]["To"]=="uncertain@example.org"
        assert received[1]["To"]=="archive-failure@example.org"
        reply=received[0]
        assert reply["From"]=="fixture@ntu.edu.tw" and reply["To"]=="office@example.org"
        assert reply["Subject"]=="Re: 台大課程" and reply["In-Reply-To"]=="<test-17@example.org>"
        assert ".hello" in reply.get_content() and "謝謝" in reply.get_content()
        assert [i for cmd,i in reads if cmd=="RETR"] == [17,17], reads
        assert ("LIST",16) in reads and ("RETR",16) not in reads
        assert tops[:15] == [(i, 32) for i in range(17, 2, -1)], tops
        assert sessions[0].count("UIDL") == 1 and "UIDL one" not in sessions[0], sessions[0]
        assert sessions[0].count("TOP") == 15 and "NOOP" not in sessions[0], sessions[0]
        assert sessions[1].count("UIDL") == 1 and "UIDL one" not in sessions[1], sessions[1]
        assert "TOP" not in sessions[1] and "RETR" not in sessions[1], sessions[1]
        assert "TOP" not in sessions[2] and "RETR" not in sessions[2], sessions[2]
        assert tops[15:18] == [(2, 32), (2, 0), (1, 0)], tops
        assert tops[18:33] == [(i, 0) for i in range(17, 2, -1)], tops
        assert tops[33:36] == [(2, 32), (2, 0), (1, 0)], tops
        for account, counts in (("delta", [5, 1]), ("uidless", [5, 5]),
                                ("single", [5, 0]), ("priority", [3]), ("large", [15, 0]), ("home", [5, 0, 5, 0, 0])):
            assert [s.count("TOP") for s in scenarios[account]] == counts, scenarios
        assert [s.count("UIDL one") for s in scenarios["single"]] == [5, 5], scenarios
        assert [s.count("UIDL one") for s in scenarios["large"]] == [15, 15], scenarios
        print("PASS  new-only refresh after renumbering, UIDL fallbacks, priority opens")
        print("PASS  first 3 rows published early, 15 messages with 1 UIDL and 15 TOP, unchanged refresh with 1 UIDL and 0 TOP")
        print("PASS  bounded TOP previews, headers-only mode and fallback, RETR only on open, no deletion or automatic resends")
