package com.scapestories;

import com.google.gson.*;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import okhttp3.*;
import net.runelite.client.util.Filepath;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** One temporary seat. Network and image work run on the serial plugin worker. */
final class PairLink {
    interface Directory { Filepath get() throws IOException; }
    private final OkHttpClient http;
    private final Directory directory;
    private final BooleanSupplier enabled;
    private volatile Call inFlight;

    PairLink(OkHttpClient client, Directory directory, BooleanSupplier enabled) {
        this.directory = directory;
        this.enabled = enabled;
        this.http = client.newBuilder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build();
    }

    void cancel() {
        Call call = inFlight;
        if (call != null) call.cancel();
    }

    boolean live() { return true; }
    private final Map<String,String> cursors = new HashMap<>();
    private final Map<String,StoryState.Story> photos = new HashMap<>();
    private String registered = "";
    private volatile long profile = StoryState.NO_PROFILE;
    volatile boolean ownHidden;
    volatile boolean reporting;
    volatile boolean slowPoll;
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
        reporting = false;
        slowPoll = false;
        session = "";
        clearIncoming();

        known = ownId = "";
        ownHidden = false;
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
        if (!enabled.getAsBoolean()) throw new IOException("API off");
        Request.Builder request = new Request.Builder().url("https://api.scapestories.ca/v2/" + path)
            .header("Cache-Control", "no-store");
        if (!"session".equals(path) || !"POST".equals(method))
            request.header("Authorization", "Bearer " + session);
        RequestBody payload = body == null ? null :
            RequestBody.create(MediaType.parse("application/json"), body.toString());
        Call call = http.newCall(request.method(method, payload).build());
        inFlight = call;
        try {
            if (!enabled.getAsBoolean()) throw new IOException("API off");
            try (Response response = call.execute()) {
                if (response.code() == 401) forgetSession();
                if (response.code() != 200) throw new IOException("HTTP " + response.code());
                if (response.body() == null) throw new IOException("Empty response");
                return response.body().byteStream().readNBytes(path.startsWith("image/") ? 200001 : 512000);
            }
        } finally { inFlight = null; }
    }

    private JsonObject json(String method, String route, JsonObject data) throws IOException {
        return new JsonParser().parse(new String(request(method,route,data),StandardCharsets.UTF_8)).getAsJsonObject();
    }

    synchronized void join(String name) throws IOException {
        if (!enabled.getAsBoolean()) throw new IOException("API off");
        if (name.isEmpty()) throw new IOException("Missing character");
        if (!registered.isEmpty() && !registered.equals(name)) throw new IOException("HTTP 409");
        if (!session.isEmpty() && System.nanoTime() < renewAt) return;
        JsonObject data = new JsonObject();
        String fingerprint = PairCredential.fingerprint(profile);
        data.addProperty("name", name);
        data.addProperty("fingerprint",fingerprint);
        data.addProperty("credential",PairCredential.load(directory.get().joinSegment("credentials"),fingerprint));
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
        if (!seat.mode.mayPublishRemotely()) throw new IOException("Sharing disabled");
        join(seat.name);
        JsonObject data = seat.access();
        if (live()) {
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

        ownHidden = false;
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

    synchronized void report(String name, StoryState.Story expected, StoryPanel.Reason reason) throws IOException {
        if (!reporting || expected == null || photos.get(name) != expected || !cursors.containsKey(name))
            throw new IOException("Story changed");
        JsonObject data = new JsonObject();
        data.addProperty("id", cursors.get(name));
        data.addProperty("reason", reason.code);
        if (!json("POST", "report", data).get("received").getAsBoolean())
            throw new IOException("Report not confirmed");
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
        reporting=response.has("report_reasons") && response.get("report_reasons").getAsBoolean();
        slowPoll=response.has("slow_poll") && response.get("slow_poll").getAsBoolean();
        postingBlocked=response.get("posting_blocked").getAsBoolean();
        ownHidden = false;
        if (response.get("own").isJsonNull()) { own=null; ownId=""; }
        else {
            JsonObject meta=response.getAsJsonObject("own");
            ownHidden = meta.has("hidden") && meta.get("hidden").getAsBoolean();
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
