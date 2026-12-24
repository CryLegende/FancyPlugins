package de.oliver.fancynpcs.skins.mineskin;

import de.oliver.fancynpcs.FancyNpcs;
import de.oliver.fancynpcs.api.skins.SkinData;
import de.oliver.fancynpcs.api.skins.SkinGeneratedEvent;
import de.oliver.fancynpcs.skins.SkinGenerationQueue;
import de.oliver.fancynpcs.skins.SkinGenerationRequest;
import de.oliver.fancynpcs.skins.SkinManagerImpl;
import de.oliver.fancynpcs.skins.SkinUtils;
import org.mineskin.data.SkinInfo;
import org.mineskin.data.Variant;
import org.mineskin.request.GenerateRequest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class MineSkinQueue implements SkinGenerationQueue {
    private static MineSkinQueue INSTANCE;
    /** Minutes before each new try of a skin that could not be generated. */
    private static final int[] RETRY_MINUTES = {5, 30, 120, 360};

    private final MineSkinAPI api;
    private final Queue<SkinGenerationRequest> queue;
    private ScheduledFuture<?> scheduler;

    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile long nextRequestTime = System.currentTimeMillis();

    private MineSkinQueue() {
        this.queue = new ConcurrentLinkedQueue<>();
        this.api = new MineSkinAPI(SkinManagerImpl.EXECUTOR);

        run();
    }

    public static MineSkinQueue get() {
        if (INSTANCE == null) {
            INSTANCE = new MineSkinQueue();
        }

        return INSTANCE;
    }

    @Override
    public void run() {
        scheduler = SkinManagerImpl.EXECUTOR.scheduleWithFixedDelay(this::poll, 5, 1, TimeUnit.SECONDS);
    }

    private void poll() {
        if (this.queue.isEmpty()) {
            return;
        }

        if (System.currentTimeMillis() < this.nextRequestTime) {
            FancyNpcs.getInstance().getFancyLogger().debug("Retrying to generate skin in " + (nextRequestTime - System.currentTimeMillis()) + "ms");
            return;
        }

        SkinGenerationRequest req = this.queue.poll();
        if (req == null) {
            return;
        }

        try {
            FancyNpcs.getInstance().getFancyLogger().debug("Fetching skin from MineSkin: " + req.getID());
            SkinInfo skin = this.api.generateSkin(toMineSkin(req));
            if (skin == null) {
                this.nextRequestTime = System.currentTimeMillis();
                retry(req);
                return;
            }
            this.failures.remove(req.getID());

            SkinData skinData = new SkinData(
                    req.getID(),
                    skin.variant() == Variant.SLIM ? SkinData.SkinVariant.SLIM : SkinData.SkinVariant.AUTO,
                    skin.texture().data().value(),
                    skin.texture().data().signature()
            );
            new SkinGeneratedEvent(req.getID(), skinData).callEvent();
        } catch (InvalidImageException e) {
            // The image of a Mojang texture does exist, so that one is worth another try. Any other address is a web page or a
            // deleted file: the npc keeps the default skin until someone gives it the address of an image.
            if (SkinUtils.isTexture(req.getID())) {
                retry(req);
            } else {
                FancyNpcs.getInstance().getFancyLogger().warn("This address is not a skin image (web page or deleted file): " + req.getID());
            }
        } catch (RatelimitException e) {
            this.nextRequestTime = e.getNextRequestTime();
            this.queue.add(req);
            FancyNpcs.getInstance().getFancyLogger().debug("Failed to generate skin: ratelimited by MineSkin, retrying in " + (nextRequestTime - System.currentTimeMillis()) + "ms");
            return;
        }

        this.nextRequestTime = System.currentTimeMillis();
    }

    /**
     * MineSkin often fails to read textures.minecraft.net by itself: the image is downloaded here and uploaded. If that fails
     * too, the address is sent as before.
     */
    private GenerateRequest toMineSkin(SkinGenerationRequest req) {
        if (!SkinUtils.isTexture(req.getID())) {
            return req.getMineskinRequest();
        }

        try {
            HttpResponse<byte[]> image = this.http.send(
                    HttpRequest.newBuilder(URI.create(req.getID().replaceFirst("^http:", "https:"))).timeout(Duration.ofSeconds(10)).build(),
                    HttpResponse.BodyHandlers.ofByteArray()
            );
            if (image.statusCode() == 200) {
                GenerateRequest upload = GenerateRequest.upload(new ByteArrayInputStream(image.body()));
                upload.variant(Variant.valueOf(req.getVariant().name()));
                return upload;
            }
        } catch (IOException | IllegalArgumentException e) {
            FancyNpcs.getInstance().getFancyLogger().debug("Could not download " + req.getID() + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        return req.getMineskinRequest();
    }

    /** A skin that could not be generated is asked again later, instead of staying missing until the next start. */
    private void retry(SkinGenerationRequest req) {
        int failed = this.failures.merge(req.getID(), 1, Integer::sum);
        if (failed > RETRY_MINUTES.length) {
            FancyNpcs.getInstance().getFancyLogger().warn("Skin not generated after " + failed + " tries, asked again at the next start: " + req.getID());
            return;
        }

        int minutes = RETRY_MINUTES[failed - 1];
        FancyNpcs.getInstance().getFancyLogger().warn("Skin not generated, next try in " + minutes + " min: " + req.getID());
        SkinManagerImpl.EXECUTOR.schedule(() -> this.add(req), minutes, TimeUnit.MINUTES);
    }

    @Override
    public void add(SkinGenerationRequest req) {
        // check if request is already in queue
        for (SkinGenerationRequest r : this.queue) {
            if (r.getID().equals(req.getID())) {
                return;
            }
        }

        this.queue.add(req);
    }

    @Override
    public void clear() {
        this.queue.clear();
    }

    @Override
    public ScheduledFuture<?> getScheduler() {
        return scheduler;
    }

}
