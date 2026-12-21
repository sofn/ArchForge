package com.lesofn.archforge.starter.requestlog;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;

/**
 * 有界请求体缓存包装：仅向堆中预读至多 {@code maxCaptureBytes + 1} 字节。
 *
 * <p>
 * 若请求体不超过上限，完整缓存在内存中供日志与下游重复读取；若超出上限，立即停止入堆并标记
 * {@link #isOverflowed()}，同时通过 {@link SequenceInputStream} 将已预读前缀与原始底层流拼接，
 * 既杜绝无界缓冲导致的 OOM DoS，也保证下游业务完整读取原始请求流。
 */
public class RequestLogRequestWrapper extends HttpServletRequestWrapper {

    static final int DEFAULT_MAX_CAPTURE_BYTES = 64 * 1024;

    private final int maxCaptureBytes;
    private final byte[] prefix;
    private final boolean overflowed;
    private final InputStream remainder;

    public RequestLogRequestWrapper(HttpServletRequest request) throws IOException {
        this(request, DEFAULT_MAX_CAPTURE_BYTES);
    }

    public RequestLogRequestWrapper(HttpServletRequest request, int maxCaptureBytes) throws IOException {
        super(request);
        this.maxCaptureBytes = Math.max(1024, maxCaptureBytes);
        request.setCharacterEncoding(StandardCharsets.UTF_8.name());

        ServletInputStream source = request.getInputStream();
        int readLimit = this.maxCaptureBytes + 1;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(Math.min(readLimit, 4096));
        byte[] chunk = new byte[4096];
        int total = 0;
        while (total < readLimit) {
            int toRead = Math.min(chunk.length, readLimit - total);
            int n = source.read(chunk, 0, toRead);
            if (n == -1) {
                break;
            }
            buffer.write(chunk, 0, n);
            total += n;
        }
        this.prefix = buffer.toByteArray();
        this.overflowed = this.prefix.length > this.maxCaptureBytes;
        this.remainder = source;
    }

    /** 已缓存的请求体原文；当 {@link #isOverflowed()} 为 true 时返回空数组以避免日志输出未脱敏截断内容。 */
    public byte[] getBody() {
        return overflowed ? new byte[0] : prefix.clone();
    }

    public boolean isOverflowed() { return overflowed; }

    public int getMaxCaptureBytes() { return maxCaptureBytes; }

    @Override
    public BufferedReader getReader() throws IOException {
        return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
    }

    @Override
    public ServletInputStream getInputStream() {
        InputStream stream = overflowed
                ? new SequenceInputStream(new ByteArrayInputStream(prefix), remainder)
                : new ByteArrayInputStream(prefix);
        return new ServletInputStream() {
            private boolean finished;

            @Override
            public int read() throws IOException {
                int b = stream.read();
                if (b == -1) {
                    finished = true;
                }
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = stream.read(b, off, len);
                if (n == -1) {
                    finished = true;
                }
                return n;
            }

            @Override
            public boolean isFinished() { return finished; }

            @Override
            public boolean isReady() { return true; }

            @Override
            public void setReadListener(ReadListener readListener) {
                // 非异步请求，无需实现
            }
        };
    }
}
