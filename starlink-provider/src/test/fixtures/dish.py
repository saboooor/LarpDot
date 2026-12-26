"""Serve the test dish on localhost for EmulatorConnectivityTest."""
import struct
from http.server import BaseHTTPRequestHandler, HTTPServer


def varint(value):
    data = bytearray()
    while value >= 128:
        data.append(value % 128 + 128)
        value //= 128
    data.append(value)
    return bytes(data)


def message(field, value):
    return varint(field * 8 + 2) + varint(len(value)) + value


def fixed_float(field, value):
    return varint(field * 8 + 5) + struct.pack("<f", value)


status = (
    message(2, varint(8) + varint(3660))
    + varint(1006 * 8) + varint(1)
    + message(1005, varint(6 * 8) + varint(1))  # Slow Ethernet link
    + fixed_float(1003, 0.125)
    + fixed_float(1007, 6_400_000)
    + fixed_float(1008, 1_200_000)
    + message(1004, fixed_float(1, 0.03))
)
payload = message(2004, status)
frame = b"\x00" + struct.pack(">I", len(payload)) + payload


class DishHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        request = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        if self.path != "/SpaceX.API.Device.Device/Handle" or request != bytes.fromhex("0000000003e23e00"):
            self.send_error(400)
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/grpc-web+proto")
        self.send_header("Content-Length", str(len(frame)))
        self.end_headers()
        self.wfile.write(frame)


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", 9201), DishHandler).serve_forever()
