package me.glor.fotorahmen;

import android.util.Base64;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Minimal WebDAV client (PROPFIND depth 1, GET, PUT) on HttpURLConnection. */
public final class Dav {
    public static final class Entry {
        public String name, etag;
        public long size;
    }

    private final String base; // encoded, ends with '/'
    private final String auth;

    public Dav(String url, String user, String pass) {
        base = encodePath(url.endsWith("/") ? url : url + "/");
        auth = "Basic " + Base64.encodeToString((user + ":" + pass).getBytes(UTF8()), Base64.NO_WRAP);
    }

    private static java.nio.charset.Charset UTF8() { return java.nio.charset.Charset.forName("UTF-8"); }

    /** Percent-encode path segments of a URL that may contain spaces/umlauts; keeps existing %xx. */
    static String encodePath(String url) {
        int i = url.indexOf("://");
        int p = url.indexOf('/', i + 3);
        if (p < 0) return url;
        String[] segs = url.substring(p + 1).split("/", -1);
        StringBuilder sb = new StringBuilder(url.substring(0, p));
        for (String seg : segs) sb.append('/').append(enc(dec(seg)));
        return sb.toString();
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    static String dec(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("Authorization", auth);
        c.setRequestProperty("User-Agent", "Fotorahmen");
        setMethod(c, method);
        return c;
    }

    /** HttpURLConnection rejects PROPFIND; set the field directly (also on the https delegate). */
    private static void setMethod(HttpURLConnection c, String method) throws IOException {
        try {
            c.setRequestMethod(method);
            return;
        } catch (java.net.ProtocolException ignored) {
        }
        try {
            Field f = HttpURLConnection.class.getDeclaredField("method");
            f.setAccessible(true);
            f.set(c, method);
            for (Class<?> k = c.getClass(); k != null; k = k.getSuperclass()) {
                try {
                    Field d = k.getDeclaredField("delegate");
                    d.setAccessible(true);
                    Object o = d.get(c);
                    if (o instanceof HttpURLConnection) f.set(o, method);
                    break;
                } catch (NoSuchFieldException ignored) {
                }
            }
        } catch (Exception e) {
            throw new IOException("cannot set method " + method, e);
        }
    }

    private static void check(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        if (code == 401) throw new IOException("Anmeldung fehlgeschlagen (401)");
        if (code >= 300) throw new IOException("HTTP " + code + " " + c.getResponseMessage());
    }

    public List<Entry> list() throws IOException {
        HttpURLConnection c = open(base, "PROPFIND");
        byte[] body = ("<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop>"
                + "<d:resourcetype/><d:getcontentlength/><d:getetag/><d:getlastmodified/>"
                + "</d:prop></d:propfind>").getBytes(UTF8());
        c.setDoOutput(true);
        c.setRequestProperty("Depth", "1");
        c.setRequestProperty("Content-Type", "application/xml; charset=utf-8");
        c.setFixedLengthStreamingMode(body.length);
        try {
            OutputStream o = c.getOutputStream();
            o.write(body);
            o.close();
            check(c);
            return parse(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private List<Entry> parse(InputStream in) throws IOException {
        List<Entry> out = new ArrayList<>();
        try {
            XmlPullParser x = Xml.newPullParser();
            x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            x.setInput(in, null);
            Entry cur = null;
            boolean collection = false;
            String lastMod = null;
            String text = null;
            for (int ev = x.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = x.next()) {
                String n = x.getName();
                if (ev == XmlPullParser.START_TAG) {
                    text = null;
                    if ("response".equals(n)) {
                        cur = new Entry();
                        collection = false;
                        lastMod = null;
                    } else if ("collection".equals(n)) collection = true;
                } else if (ev == XmlPullParser.TEXT) {
                    text = x.getText();
                } else if (ev == XmlPullParser.END_TAG && cur != null) {
                    String t = text == null ? "" : text.trim();
                    if ("href".equals(n)) {
                        String h = t.endsWith("/") ? t.substring(0, t.length() - 1) : t;
                        cur.name = dec(h.substring(h.lastIndexOf('/') + 1));
                    } else if ("getcontentlength".equals(n)) {
                        try { cur.size = Long.parseLong(t); } catch (Exception ignored) { }
                    } else if ("getetag".equals(n)) cur.etag = t;
                    else if ("getlastmodified".equals(n)) lastMod = t;
                    else if ("response".equals(n)) {
                        if (!collection && cur.name != null && !cur.name.isEmpty()) {
                            if (cur.etag == null || cur.etag.isEmpty()) cur.etag = lastMod + "/" + cur.size;
                            out.add(cur);
                        }
                        cur = null;
                    }
                    text = null;
                }
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("PROPFIND-Antwort unlesbar", e);
        } finally {
            in.close();
        }
        return out;
    }

    public void download(String name, File dest) throws IOException {
        HttpURLConnection c = open(base + enc(name), "GET");
        File tmp = new File(dest.getPath() + ".part");
        try {
            check(c);
            InputStream in = c.getInputStream();
            OutputStream o = new FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int r;
            try {
                while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
            } finally {
                o.close();
                in.close();
            }
            if (!tmp.renameTo(dest)) throw new IOException("rename failed");
        } finally {
            tmp.delete();
            c.disconnect();
        }
    }

    public String getText(String name) throws IOException {
        HttpURLConnection c = open(base + enc(name), "GET");
        try {
            if (c.getResponseCode() == 404) return null;
            check(c);
            return readAll(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    public void putText(String name, String content) throws IOException {
        HttpURLConnection c = open(base + enc(name), "PUT");
        byte[] b = content.getBytes(UTF8());
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setFixedLengthStreamingMode(b.length);
        try {
            OutputStream o = c.getOutputStream();
            o.write(b);
            o.close();
            check(c);
        } finally {
            c.disconnect();
        }
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        try {
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
        } finally {
            in.close();
        }
        return bo.toString("UTF-8");
    }
}
