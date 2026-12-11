"""Local TCP proxy that adds a fixed delay, for the two-client test at realistic latency.

    python tools/mp/latency_proxy.py <listen_port> <target_port> <round_trip_ms>

Listens on 127.0.0.1:<listen_port> and forwards every connection to 127.0.0.1:<target_port>. Each direction
holds data for half the round trip before passing it on, in order, so the client sees a steady ping of about
<round_trip_ms> (Minecraft's own ping includes it). No jitter or loss. Dev tool only; binds to 127.0.0.1.
"""
import asyncio
import sys
import time


async def pump(reader, writer, delay):
    queue = asyncio.Queue()

    async def read():
        try:
            while data := await reader.read(65536):
                await queue.put((time.monotonic() + delay, data))
        except (ConnectionError, OSError):
            pass
        await queue.put(None)

    async def write():
        try:
            while (item := await queue.get()) is not None:
                release, data = item
                wait = release - time.monotonic()
                if wait > 0:
                    await asyncio.sleep(wait)
                writer.write(data)
                await writer.drain()
        except (ConnectionError, OSError):
            pass
        finally:
            writer.close()

    await asyncio.gather(read(), write())


async def main(listen_port, target_port, round_trip_ms):
    delay = round_trip_ms / 2000.0

    async def handle(client_reader, client_writer):
        try:
            server_reader, server_writer = await asyncio.open_connection("127.0.0.1", target_port)
        except OSError:
            client_writer.close()
            return
        await asyncio.gather(pump(client_reader, server_writer, delay), pump(server_reader, client_writer, delay))

    server = await asyncio.start_server(handle, "127.0.0.1", listen_port)
    print(f"latency proxy 127.0.0.1:{listen_port} -> {target_port}, {round_trip_ms} ms round trip", flush=True)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main(int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3])))
