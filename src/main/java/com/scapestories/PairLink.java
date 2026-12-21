package com.scapestories;

import com.google.gson.*;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** One temporary seat. Network and image work run on the serial plugin worker. */
final class PairLink {
    boolean live() { return true; }
    private final Map<String,String> cursors = new HashMap<>();
    private final Map<String,StoryState.Story> photos = new HashMap<>();
    private String registered = "";
    private volatile long profile = StoryState.NO_PROFILE;
    volatile boolean postingBlocked;

    void bindProfile(long account) {
        if (account == StoryState.NO_PROFILE || (profile != StoryState.NO_PROFILE && profile != account))
            throw new IllegalStateException("Restart to switch characters");
        profile = account;
    }
    volatile String peer = "";
    volatile String peerId = "";
    private String known = "", ownId = "";
    private StoryState.Story incoming, own;

    private String session = "";
    private long renewAt;

    private void forgetSession() {
        session = "";
        clearIncoming();

        known = ownId = "";
        own = incoming = null;
        peer = peerId = "";
    }

    synchronized void signOut() {
        try {
            if (!session.isEmpty()) request("DELETE","session",null);
        } catch (IOException ignored) {
            // The server independently expires idle sessions.
        } finally { forgetSession(); }
    }

    synchronized void clearIncoming() {
        photos.clear(); cursors.clear();
        incoming = null;
        known = "";
    }

    static final class Snapshot {
        final String name, peerId;
        final StoryState.Privacy mode;
        final boolean added;
        final List<String> friends;
        Snapshot(String name, StoryState.Privacy mode, List<String> friends) {
            this.name=name; this.mode=mode; this.friends=List.copyOf(friends);
            added=false; peerId="";
        }
        Snapshot(String name, String peerId, StoryState.Privacy mode, boolean added) {
            this.name = name;
            this.peerId = peerId;
            this.mode = mode;
            this.added = added; friends=List.of();
        }
        Snapshot ownerOnly() {
            return new Snapshot(name, "", StoryState.Privacy.OFF, false);
        }
        JsonObject access() {
            JsonObject data = new JsonObject();
            data.addProperty("mode", mode.name());
            data.addProperty("grant", added && mode == StoryState.Privacy.FRIENDS ? peerId : "");
            return data;
        }
    }

    private byte[] request(String method, String path, JsonObject body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://stories.kcharlebois.com/v2/"+path).openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(2000);
        c.setReadTimeout(4000);
        c.setRequestMethod(method);
        if (!"session".equals(path) || !"POST".equals(method)) c.setRequestProperty("Authorization","Bearer "+session);
        try {
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(payload.length);
                try (OutputStream out = c.getOutputStream()) { out.write(payload); }
            }
            int status = c.getResponseCode();
            if (status == 401) forgetSession();
            if (status != 200) throw new IOException("HTTP "+status);
            try (InputStream in = c.getInputStream()) { return in.readNBytes(path.startsWith("image/") ? 200001 : 512000); }
        } finally { c.disconnect(); }
    }

    private JsonObject json(String method, String route, JsonObject data) throws IOException {
        return new JsonParser().parse(new String(request(method,route,data),StandardCharsets.UTF_8)).getAsJsonObject();
    }

    synchronized void join(String name) throws IOException {
        if (name.isEmpty()) throw new IOException("Missing character");
        if (!registered.isEmpty() && !registered.equals(name)) throw new IOException("HTTP 409");
        if (!session.isEmpty() && System.nanoTime() < renewAt) return;
        JsonObject data = new JsonObject();
        String fingerprint = PairCredential.fingerprint(profile);
        java.nio.file.Path directory = net.runelite.client.RuneLite.RUNELITE_DIR.toPath()
            .resolve("scape-stories").resolve("credentials");
        data.addProperty("name", name);
        data.addProperty("fingerprint",fingerprint);
        data.addProperty("credential",PairCredential.load(directory,fingerprint));
        JsonObject result = json("POST",live() ? "session" : "join",data);
        session = result.get("session").getAsString();
        renewAt = System.nanoTime() + (result.get("lifetime").getAsLong()-30)*1_000_000_000L;

        registered = name;
    }

    static byte[] encode(BufferedImage image) throws IOException {
        while (true) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(bytes)) {
                if (!ImageIO.write(image,"jpeg",stream)) throw new IOException("JPEG encoder unavailable");
            }
            if (bytes.size() <= 200000) return bytes.toByteArray();
            if (image.getWidth() < 2 || image.getHeight() < 2) throw new IOException("Image too large");
            image = StoryImages.cropAndScale(image,new Rectangle(image.getWidth(),image.getHeight()),
                image.getWidth()*3/4,image.getHeight()*3/4);
        }
    }

    private StoryState.Story load(JsonObject meta) throws IOException {
        String id = meta.get("id").getAsString();
        if (!id.matches("[0-9a-f]{32}")) throw new IOException("Invalid story");
        byte[] bytes = request("GET","image/"+id,null);
        if (bytes.length > 200000) throw new IOException("Image too large");
        BufferedImage image;
        try (MemoryCacheImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            javax.imageio.ImageReader reader = ImageIO.getImageReadersByFormatName("JPEG").next();
            try {
                reader.setInput(stream);
                if (reader.getWidth(0)>1920 || reader.getHeight(0)>1920 || (long)reader.getWidth(0)*reader.getHeight(0)>1920*1080) throw new IOException("Image too large");
                image = reader.read(0);
            } finally { reader.dispose(); }
        }
        return new StoryState.Story(image,meta.get("caption").getAsString(),
            Instant.ofEpochSecond(meta.get("created").getAsLong()),Instant.ofEpochSecond(meta.get("expires").getAsLong()));
    }

    synchronized StoryState.Story post(Snapshot seat, BufferedImage image, String caption, long hours) throws IOException {
        join(seat.name);
        JsonObject data = seat.access();
        if (live()) {
            if (!seat.mode.mayPublishRemotely()) throw new IOException("Sharing disabled");
            data.remove("grant");
            JsonArray allow = new JsonArray();
            if (seat.mode == StoryState.Privacy.FRIENDS) seat.friends.forEach(allow::add);
            data.add("allow", allow);
        }
        data.addProperty("image",Base64.getEncoder().encodeToString(encode(image)));
        data.addProperty("hours",hours);
        data.addProperty("caption",caption);
        JsonObject response = json("PUT","story",data);
        own = new StoryState.Story(image,caption,Instant.ofEpochSecond(response.get("created").getAsLong()),
            Instant.ofEpochSecond(response.get("expires").getAsLong()));

        ownId = response.get("id").getAsString();
        return own;
    }

    synchronized void delete(String name) throws IOException {
        join(name);
        request("DELETE","story",null);

        own = null;
        ownId = "";
    }

    static final class Result {
        final StoryState.Story own, friend;
        final int level;
        final Map<String,StoryState.Story> friends;
        Result(StoryState.Story own, Map<String,StoryState.Story> items) {
            this.own=own; friends=Map.copyOf(items); friend=null; level=-1;
        }
        Result(StoryState.Story own, StoryState.Story friend, int level) {
            this.own = own;
            this.friend = friend;
            this.level = level; friends=Map.of();
        }
    }

    synchronized Result poll(Snapshot seat) throws IOException {
        join(seat.name);
        return livePoll(seat);
    }

    private Result livePoll(Snapshot seat) throws IOException {
        JsonObject data = new JsonObject(), watch = new JsonObject();
        cursors.keySet().retainAll(seat.friends);
        photos.keySet().retainAll(seat.friends);
        for (String name : seat.friends) watch.addProperty(name,cursors.getOrDefault(name,""));
        data.add("known",watch);
        data.addProperty("mode",seat.mode.name());
        JsonObject response = json("POST","poll",data);
        postingBlocked=response.get("posting_blocked").getAsBoolean();
        if (response.get("own").isJsonNull()) { own=null; ownId=""; }
        else {
            JsonObject meta=response.getAsJsonObject("own");
            if (!meta.get("id").getAsString().equals(ownId)) {
                own=load(meta); ownId=meta.get("id").getAsString();
            }
        }
        JsonObject changes=response.getAsJsonObject("changes");
        for (String n : changes.keySet()) {
            photos.remove(n); cursors.remove(n);
        }
        // Bound downloads per tick and decoded cache size. Pending IDs are requested again.
        int budget=3;
        for (String n : changes.keySet()) {
            if (!watch.has(n) || changes.get(n).isJsonNull() || budget-- <= 0) continue;
            JsonObject meta=changes.getAsJsonObject(n);
            try {
                StoryState.Story full=load(meta);
                BufferedImage img=full.image;
                int w = seat.friends.size()>80 ? 256 : 640;
                if (img.getWidth()>w || img.getHeight()>w)
                    img=StoryImages.cropAndScale(img,new Rectangle(img.getWidth(),img.getHeight()),w,w);
                photos.put(n,new StoryState.Story(img,full.caption,full.created,full.expires));
                cursors.put(n,meta.get("id").getAsString());
            } catch (IOException ex) {
                if (!"HTTP 404".equals(ex.getMessage())) throw ex;
            }
        }
        return new Result(own,photos);
    }
}
