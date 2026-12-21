package com.lesofn.archforge.starter.requestlog;

import static java.nio.charset.StandardCharsets.UTF_8;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;

/**
 * 有界响应体 tee 捕获：写往客户端的同时按上限镜像 JSON 响应到内存，避免大响应 OOM 与逐字节写入开销。
 */
public class RequestLogResponseWrapper extends HttpServletResponseWrapper {

    static final int DEFAULT_MAX_CAPTURE_BYTES = 64 * 1024;

    private final int maxCaptureBytes;
    private final ByteArrayOutputStream bos = new ByteArrayOutputStream();
    private boolean overflowed;
    private @Nullable ServletOutputStream cachedOutputStream;
    private @Nullable PrintWriter cachedWriter;

    public RequestLogResponseWrapper(HttpServletResponse response) {
        this(response, DEFAULT_MAX_CAPTURE_BYTES);
    }

    public RequestLogResponseWrapper(HttpServletResponse response, int maxCaptureBytes) {
        super(response);
        this.maxCaptureBytes = Math.max(1024, maxCaptureBytes);
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        if (cachedOutputStream == null) {
            ServletOutputStream target = super.getOutputStream();
            cachedOutputStream = new ServletOutputStream() {
                @Override
                public boolean isReady() { return target.isReady(); }

                @Override
                public void setWriteListener(WriteListener writeListener) {
                    target.setWriteListener(writeListener);
                }

                @Override
                public void write(int b) throws IOException {
                    target.write(b);
                    captureByte(b);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    target.write(b, off, len);
                    captureBytes(b, off, len);
                }

                @Override
                public void flush() throws IOException {
                    target.flush();
                }

                @Override
                public void close() throws IOException {
                    target.close();
                }
            };
        }
        return cachedOutputStream;
    }

    @Override
    public PrintWriter getWriter() throws IOException {
        if (cachedWriter == null) {
            cachedWriter = new BoundedTeePrintWriter(super.getWriter());
        }
        return cachedWriter;
    }

    public byte[] toByteArray() {
        return overflowed ? new byte[0] : bos.toByteArray();
    }

    public boolean isOverflowed() { return overflowed; }

    public int getMaxCaptureBytes() { return maxCaptureBytes; }

    private boolean isCapturableContentType() {
        String contentType = getContentType();
        return contentType != null && Strings.CI.contains(contentType, "application/json");
    }

    private void captureByte(int b) {
        if (overflowed || !isCapturableContentType()) {
            return;
        }
        if (bos.size() + 1 > maxCaptureBytes) {
            overflowed = true;
            bos.reset();
            return;
        }
        bos.write(b);
    }

    private void captureBytes(byte[] b, int off, int len) {
        if (len <= 0 || overflowed || !isCapturableContentType()) {
            return;
        }
        if (bos.size() + len > maxCaptureBytes) {
            overflowed = true;
            bos.reset();
            return;
        }
        bos.write(b, off, len);
    }

    private void captureString(String s) {
        if (s.isEmpty() || overflowed || !isCapturableContentType()) {
            return;
        }
        byte[] bytes = s.getBytes(UTF_8);
        captureBytes(bytes, 0, bytes.length);
    }

    private final class BoundedTeePrintWriter extends PrintWriter {

        BoundedTeePrintWriter(PrintWriter main) {
            super(main);
        }

        @Override
        public void write(int c) {
            super.write(c);
            captureString(String.valueOf((char) c));
        }

        @Override
        public void write(char[] buf, int off, int len) {
            super.write(buf, off, len);
            if (len > 0) {
                captureString(new String(buf, off, len));
            }
        }

        @Override
        public void write(String s, int off, int len) {
            super.write(s, off, len);
            if (len > 0) {
                captureString(s.substring(off, off + len));
            }
        }
    }
}
