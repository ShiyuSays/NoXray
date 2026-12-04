package com.says.noxray.engine;

import java.util.concurrent.atomic.AtomicLong;

/** 运行统计，只使用原子类型，可从区域线程安全累加。 */
public final class Stats {

    private final AtomicLong scannedChunks = new AtomicLong();
    private final AtomicLong publishedChunks = new AtomicLong();
    private final AtomicLong fakeBlocks = new AtomicLong();
    private final AtomicLong realBlocks = new AtomicLong();
    private final AtomicLong packets = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final AtomicLong lastScanMillis = new AtomicLong();

    public void scannedChunk(long millis) {
        scannedChunks.incrementAndGet();
        lastScanMillis.set(millis);
    }

    public void publishedChunk() {
        publishedChunks.incrementAndGet();
    }

    public void fakeBlock() {
        fakeBlocks.incrementAndGet();
    }

    public void realBlock() {
        realBlocks.incrementAndGet();
    }

    public void packet() {
        packets.incrementAndGet();
    }

    public void error() {
        errors.incrementAndGet();
    }

    public long getScannedChunks() {
        return scannedChunks.get();
    }

    public long getPublishedChunks() {
        return publishedChunks.get();
    }

    public long getFakeBlocks() {
        return fakeBlocks.get();
    }

    public long getRealBlocks() {
        return realBlocks.get();
    }

    public long getPackets() {
        return packets.get();
    }

    public long getErrors() {
        return errors.get();
    }

    public long getLastScanMillis() {
        return lastScanMillis.get();
    }

    public String summary() {
        return "扫描区块=" + scannedChunks.get()
                + ", 发布区块=" + publishedChunks.get()
                + ", 假方块=" + fakeBlocks.get()
                + ", 真实方块=" + realBlocks.get()
                + ", 数据包=" + packets.get()
                + ", 错误=" + errors.get()
                + ", 最近扫描=" + lastScanMillis.get() + "ms";
    }
}
