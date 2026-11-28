package mcassets;

import dev.simplified.image.ImageData;
import dev.simplified.image.ImageFactory;
import dev.simplified.image.ImageFormat;
import dev.simplified.image.PixelBuffer;
import dev.simplified.image.StaticImageData;
import lib.minecraft.renderer.FluidRenderer;
import lib.minecraft.renderer.ItemRenderer;
import lib.minecraft.renderer.PortalRenderer;
import lib.minecraft.renderer.call.request.AnimationOptions;
import lib.minecraft.renderer.call.request.DecorationOptions;
import lib.minecraft.renderer.call.request.FluidOptions;
import lib.minecraft.renderer.call.request.ItemContext;
import lib.minecraft.renderer.call.request.ItemOptions;
import lib.minecraft.renderer.call.request.OutputOptions;
import lib.minecraft.renderer.call.request.PortalOptions;
import lib.minecraft.renderer.call.result.RenderResult;
import lib.minecraft.renderer.call.result.Substitution;
import lib.minecraft.renderer.content.client.ClientAcquisition;
import lib.minecraft.renderer.content.client.ClientOptions;
import lib.minecraft.renderer.content.index.RendererContext;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Loads one 26.3 context and renders a batch of jobs, writing PNGs and JSONL results. */
public final class Render {

    private Render() {
    }

    public static void run(Jobs.RenderRequest request, PrintStream protocol) throws Exception {
        ClientOptions options = ClientOptions.builder()
            .version(request.version())
            .cacheRoot(new File(request.cacheRoot()))
            .build();

        RendererContext context = RendererContext.load(ClientAcquisition.acquire(options));
        ItemRenderer items = new ItemRenderer(context);
        FluidRenderer fluids = new FluidRenderer(context);
        PortalRenderer portals = new PortalRenderer(context);

        File output = new File(request.outputDir());
        if (!output.isDirectory() && !output.mkdirs()) {
            throw new IllegalStateException("Could not create output directory " + output);
        }

        int workers = Math.max(1, request.workers());
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CompletionService<Jobs.RenderResult> completed = new ExecutorCompletionService<>(pool);
        List<Future<Jobs.RenderResult>> futures = new ArrayList<>();

        for (Jobs.RenderJob job : request.jobs()) {
            futures.add(completed.submit(() -> renderOne(context, items, fluids, portals, request, job)));
        }

        for (int i = 0; i < futures.size(); i++) {
            Jobs.RenderResult result = completed.take().get();
            protocol.println(new com.google.gson.Gson().toJson(result));
            protocol.flush();
        }

        pool.shutdown();
    }

    private static Jobs.RenderResult renderOne(
        RendererContext context,
        ItemRenderer items,
        FluidRenderer fluids,
        PortalRenderer portals,
        Jobs.RenderRequest request,
        Jobs.RenderJob job
    ) {
        long started = System.currentTimeMillis();
        String renderId = job.renderId() == null || job.renderId().isBlank() ? job.id() : job.renderId();
        File target = new File(new File(request.outputDir()), job.file());
        String kind = job.kind() == null ? "auto" : job.kind();

        try {
            lib.minecraft.renderer.call.result.RenderResult rendered = switch (kind) {
                case "fluid" -> fluids.render(FluidOptions.builder()
                    .fluid(FluidOptions.Fluid.valueOf(job.fluid()))
                    .type(FluidOptions.Type.ISOMETRIC_3D)
                    .output(OutputOptions.builder().canvasSize(request.size()).build())
                    .build());
                case "portal" -> portals.render(PortalOptions.builder()
                    .portal(PortalOptions.Portal.valueOf(job.portal()))
                    .type(PortalOptions.Type.ISOMETRIC_3D)
                    .animation(AnimationOptions.builder().frameCount(1).build())
                    .output(OutputOptions.builder().canvasSize(request.size()).build())
                    .build());
                default -> items.render(itemOptions(request, job, renderId));
            };

            ImageData image = rendered.image();
            PixelBuffer pixels = image.toPixelBuffer();
            long nonTransparent = countNonTransparent(pixels);
            List<Jobs.SubstitutionDto> substitutions = substitutions(rendered);

            if (nonTransparent == 0) {
                return result(job, "skipped", image.getWidth(), image.getHeight(), 0,
                    substitutions, started, "empty icon");
            }

            if (!substitutions.isEmpty()) {
                // A registered id the index cannot draw (fire, redstone wire, bubble column)
                // reports a missing subject; that is a skip, not a broken render. Any other
                // stand-in would paint a checkerboard, so it is a failure and is not written.
                boolean onlyMissingSubject = substitutions.stream()
                    .allMatch(substitution -> substitution.kind().equals("SUBJECT"));
                if (onlyMissingSubject) {
                    return result(job, "skipped", image.getWidth(), image.getHeight(), nonTransparent,
                        substitutions, started, "no renderable model");
                }
                return result(job, "failed", image.getWidth(), image.getHeight(), nonTransparent,
                    substitutions, started, "renderer used stand-ins: " + substitutions);
            }

            File parent = target.getParentFile();
            if (parent != null) Files.createDirectories(parent.toPath());
            File temporary = new File(parent, target.getName() + ".tmp");
            ImageData still = image.isAnimated()
                ? StaticImageData.of(image.getFrames().get(0).pixels())
                : image;
            ImageFactory.toFile(still, ImageFormat.PNG, temporary);
            try {
                Files.move(temporary.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFailed) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            return result(job, "rendered", image.getWidth(), image.getHeight(), nonTransparent,
                substitutions, started, null);
        } catch (Throwable error) {
            return result(job, "failed", 0, 0, 0, List.of(), started,
                error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static ItemOptions itemOptions(Jobs.RenderRequest request, Jobs.RenderJob job, String renderId) {
        ItemOptions.Builder builder = ItemOptions.builder()
            .itemId(renderId)
            .type(ItemOptions.Type.GUI_ICON)
            .animateGlint(false)
            .output(OutputOptions.builder().canvasSize(request.size()).build());

        if (job.potionEffect() != null) {
            builder.context(ItemContext.builder().itemId(renderId).potionEffect(job.potionEffect()).build());
        }

        DecorationOptions.Builder decoration = DecorationOptions.builder();
        boolean decorated = false;
        if (job.leatherColor() != null) {
            decoration.leatherColor(job.leatherColor());
            decorated = true;
        }
        if (job.fireworkColor() != null) {
            decoration.fireworkColor(job.fireworkColor());
            decorated = true;
        }
        if (decorated) builder.decoration(decoration.build());

        return builder.build();
    }

    private static List<Jobs.SubstitutionDto> substitutions(
        lib.minecraft.renderer.call.result.RenderResult rendered
    ) {
        List<Jobs.SubstitutionDto> substitutions = new ArrayList<>();
        for (Substitution substitution : rendered.substitutions()) {
            substitutions.add(new Jobs.SubstitutionDto(
                substitution.kind().name(),
                substitution.state().name(),
                substitution.id(),
                substitution.namedBy().orElse(null)
            ));
        }
        return substitutions;
    }

    private static long countNonTransparent(PixelBuffer pixels) {
        long count = 0;
        for (int argb : pixels.data()) {
            if ((argb >>> 24) != 0) count++;
        }
        return count;
    }

    private static Jobs.RenderResult result(
        Jobs.RenderJob job,
        String status,
        int width,
        int height,
        long nonTransparent,
        List<Jobs.SubstitutionDto> substitutions,
        long started,
        String error
    ) {
        return new Jobs.RenderResult(
            "result",
            job.id(),
            job.variantId(),
            job.file(),
            status,
            width,
            height,
            nonTransparent,
            substitutions,
            System.currentTimeMillis() - started,
            error
        );
    }
}
