import json
import os
import re
import socket
import ssl
import subprocess
import threading
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
BASE = os.environ.get("HARNESS_OUT", "/tmp/volna-strategy-harness")
CIADPI = os.environ.get("CIADPI", "ciadpi")
KOTLIN = os.path.join(
    ROOT, "app/src/main/java/com/volna/player/net/BypassStrategies.kt"
)
TLS_PORT = 18443
DPI_PORT = 18444
os.makedirs(BASE, exist_ok=True)
CERT = os.path.join(BASE, "cert.pem")
KEY = os.path.join(BASE, "key.pem")

if not os.path.exists(CERT):
    subprocess.run([
        "openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
        "-keyout", KEY, "-out", CERT, "-days", "2",
        "-subj", "/CN=www.youtube.com",
        "-addext", "subjectAltName=DNS:www.youtube.com,DNS:youtube.com,DNS:example.com",
    ], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
ctx.load_cert_chain(CERT, KEY)


def tls_handle(conn):
    try:
        conn.settimeout(4)
        tls = ctx.wrap_socket(conn, server_side=True)
        try:
            tls.recv(65536)
            tls.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK")
        finally:
            try:
                tls.close()
            except Exception:
                pass
    except Exception:
        pass
    finally:
        try:
            conn.close()
        except Exception:
            pass


def serve_tls():
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", TLS_PORT))
    srv.listen(128)
    while True:
        conn, _ = srv.accept()
        threading.Thread(target=tls_handle, args=(conn,), daemon=True).start()


def pump(src, dst):
    try:
        while True:
            data = src.recv(65536)
            if not data:
                break
            dst.sendall(data)
    except Exception:
        pass
    finally:
        try:
            dst.shutdown(socket.SHUT_WR)
        except Exception:
            pass


def dpi_handle(conn):
    try:
        conn.settimeout(3)
        first = conn.recv(8192)
        if not first:
            return
        # Наивный DPI: видит SNI в первом сегменте — рвёт соединение.
        if b"youtube.com" in first:
            return
        upstream = socket.create_connection(("127.0.0.1", TLS_PORT), timeout=3)
        upstream.sendall(first)
        threading.Thread(target=pump, args=(conn, upstream), daemon=True).start()
        pump(upstream, conn)
        try:
            upstream.close()
        except Exception:
            pass
    except Exception:
        pass
    finally:
        try:
            conn.close()
        except Exception:
            pass


def serve_dpi():
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", DPI_PORT))
    srv.listen(128)
    while True:
        conn, _ = srv.accept()
        threading.Thread(target=dpi_handle, args=(conn,), daemon=True).start()


def parse_strategies():
    text = open(KOTLIN, encoding="utf-8").read()
    out = []
    for match in re.finditer(
        r'Strategy\(\s*"([^"]+)"\s*,\s*listOf\((.*?)\)\s*,?\s*\)',
        text,
        re.S,
    ):
        name = match.group(1)
        args = re.findall(r'"([^"]*)"', match.group(2))
        out.append({"name": name, "args": args})
    return out


def curl(port, target_port):
    cmd = [
        "curl", "-s", "-o", "/dev/null", "-w", "%{http_code} %{time_total}",
        "--max-time", "5", "-k", "--socks5", f"127.0.0.1:{port}",
        "--resolve", f"www.youtube.com:{target_port}:127.0.0.1",
        f"https://www.youtube.com:{target_port}/",
    ]
    try:
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=8)
        out = res.stdout.strip()
        if not out:
            return "000 0"
        return out
    except Exception:
        return "000 0"


def main():
    threading.Thread(target=serve_tls, daemon=True).start()
    threading.Thread(target=serve_dpi, daemon=True).start()
    time.sleep(0.5)
    strategies = parse_strategies()
    print(f"strategies: {len(strategies)}", flush=True)
    results = []
    for i, strategy in enumerate(strategies):
        port = 18500 + i
        proc = subprocess.Popen(
            [CIADPI, "-i", "127.0.0.1", "-p", str(port)] + strategy["args"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        time.sleep(0.45)
        normal = curl(port, TLS_PORT)
        dpi = curl(port, DPI_PORT)
        proc.terminate()
        try:
            proc.wait(timeout=2)
        except Exception:
            proc.kill()
        normal_ok = normal.split()[0] == "200"
        dpi_ok = dpi.split()[0] == "200"
        result = {
            "index": i,
            "name": strategy["name"],
            "normal": normal_ok,
            "dpi": dpi_ok,
            "normal_raw": normal,
            "dpi_raw": dpi,
            "args": strategy["args"],
        }
        results.append(result)
        print(
            f"{i:>2} {'OK ' if normal_ok else 'BAD'} "
            f"{'DPI' if dpi_ok else '---'}  {strategy['name']}",
            flush=True,
        )
        time.sleep(0.15)
    with open(os.path.join(BASE, "results.json"), "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    normal_ok = [r for r in results if r["normal"]]
    both = [r for r in results if r["normal"] and r["dpi"]]
    print("\nnormal TLS:", len(normal_ok), "/", len(results))
    print("normal + naive DPI:", len(both), "/", len(results))
    print("\nBOTH:")
    for r in both:
        print(f"  {r['index']:>2} {r['name']}")


main()
