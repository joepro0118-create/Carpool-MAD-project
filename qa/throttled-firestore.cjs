const net = require("node:net");
const { performance } = require("node:perf_hooks");

const upstreamPort = Number(process.argv[2] ?? 19087);
const listenPort = Number(process.argv[3] ?? 19088);
const delayMs = 50;
const speedKbps = 1500;
const maxPendingBytes = 256 * 1024;

function relay(source, target) {
  const queue = [];
  let pendingBytes = 0;
  let availableAt = 0;
  let timer;
  let ended = false;

  function schedule() {
    if (timer !== undefined || queue.length === 0) return;
    timer = setTimeout(flush, Math.ceil(queue[0].sendAt - performance.now()));
  }

  function flush() {
    timer = undefined;
    while (queue.length && queue[0].sendAt <= performance.now()) {
      const { chunk } = queue.shift();
      target.write(chunk, () => {
        pendingBytes -= chunk.length;
        if (ended && pendingBytes === 0) target.end();
        if (!ended && pendingBytes < maxPendingBytes) source.resume();
      });
    }
    schedule();
  }

  source.on("data", (chunk) => {
    // Chunks can travel in parallel after transmission, so a burst gets one propagation delay.
    availableAt = Math.max(availableAt, performance.now()) + chunk.length * 8 / speedKbps;
    queue.push({ chunk, sendAt: availableAt + delayMs });
    pendingBytes += chunk.length;
    if (pendingBytes >= maxPendingBytes) source.pause();
    schedule();
  });

  source.on("end", () => {
    ended = true;
    if (pendingBytes === 0) target.end();
  });

  return () => clearTimeout(timer);
}

net.createServer({ allowHalfOpen: true }, (device) => {
  const firestore = net.createConnection({ port: upstreamPort, host: "127.0.0.1", allowHalfOpen: true });
  device.setNoDelay(true);
  firestore.setNoDelay(true);
  const cancelDeviceRelay = relay(device, firestore);
  const cancelFirestoreRelay = relay(firestore, device);
  const closeRelay = () => {
    cancelDeviceRelay();
    cancelFirestoreRelay();
    device.destroy();
    firestore.destroy();
  };
  device.on("error", closeRelay);
  firestore.on("error", closeRelay);
  device.on("close", closeRelay);
  firestore.on("close", closeRelay);
}).listen(listenPort, "127.0.0.1", () => {
  console.log(`QA Firestore link 127.0.0.1:${listenPort} → :${upstreamPort}, ${delayMs} ms one way at ${speedKbps} kb/s per direction`);
});
