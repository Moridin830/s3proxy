/*
 * Copyright 2014-2026 Andrew Gaul <andrew@gaul.org>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.gaul.s3proxy;

import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Streams a large request body to a temporary file while computing its
 * SHA-256 digest, so the heap never holds the full body.  After
 * {@link #spoolAndHash} the caller reads back through this InputStream,
 * which is backed by the spool file.  The spool file is deleted when this
 * stream is closed.
 *
 * <p>This avoids the {@code OutOfMemoryError: Java heap space} that occurs
 * when the proxy buffers large PUT bodies (500 MB – 4 GB) in memory solely
 * to verify the AWS Signature V4 {@code x-amz-content-sha256} header before
 * forwarding the data to Swift.
 */
final class SpoolInputStream extends InputStream {

    private static final int BUFFER_SIZE = 256 * 1024; // 256 KB

    private final Path spoolFile;
    private InputStream delegate;
    private final String hexDigest;

    /**
     * Reads {@code source} to a temp file, computes its SHA-256, then
     * positions the stream at the beginning of the file for downstream reads.
     */
    static SpoolInputStream spoolAndHash(InputStream source,
            long declaredLength, String algorithm)
            throws IOException, NoSuchAlgorithmException {

        Path tmp = Files.createTempFile("s3proxy-spool-", ".tmp");
        String hex;
        try {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            try (var fos = new FileOutputStream(tmp.toFile());
                 var dos = new DigestOutputStream(fos, md)) {
                byte[] buf = new byte[BUFFER_SIZE];
                long remaining = declaredLength >= 0 ? declaredLength
                        : Long.MAX_VALUE;
                while (remaining > 0) {
                    int want = (int) Math.min(buf.length, remaining);
                    int n = source.read(buf, 0, want);
                    if (n == -1) {
                        break;
                    }
                    dos.write(buf, 0, n);
                    if (declaredLength >= 0) {
                        remaining -= n;
                    }
                }
            }
            hex = HexFormat.of().formatHex(md.digest());
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        InputStream fileStream;
        try {
            fileStream = new BufferedInputStream(
                    new FileInputStream(tmp.toFile()), BUFFER_SIZE);
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        return new SpoolInputStream(tmp, fileStream, hex);
    }

    private SpoolInputStream(Path spoolFile, InputStream delegate,
            String hexDigest) {
        this.spoolFile = spoolFile;
        this.delegate = delegate;
        this.hexDigest = hexDigest;
    }

    /** The lowercase hex SHA-256 of the spooled body. */
    String getHexDigest() {
        return hexDigest;
    }

    @Override
    public int read() throws IOException {
        return delegate.read();
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        return delegate.read(b, off, len);
    }

    @Override
    public long skip(long n) throws IOException {
        return delegate.skip(n);
    }

    @Override
    public int available() throws IOException {
        return delegate.available();
    }

    @Override
    public void close() throws IOException {
        try {
            delegate.close();
        } finally {
            Files.deleteIfExists(spoolFile);
        }
    }
}
