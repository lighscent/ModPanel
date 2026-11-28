package mcassets;

import java.util.List;

public final class Jobs {

    private Jobs() {
    }

    public record CatalogRequest(String version, String cacheRoot) {
    }

    public record CatalogEntry(String id, String name, String model, Boolean hasItem) {
    }

    public record Effect(String id, String name) {
    }

    public record Dye(String id, String name, int argb) {
    }

    public record CatalogPayload(
        String minecraftVersion,
        String jar,
        List<CatalogEntry> blocks,
        List<CatalogEntry> items,
        List<Effect> effects,
        List<Dye> dyes
    ) {
    }

    public record RenderRequest(
        String version,
        String cacheRoot,
        String outputDir,
        int size,
        int workers,
        List<RenderJob> jobs
    ) {
    }

    public record RenderJob(
        String id,
        String renderId,
        String kind,
        String variant,
        String variantId,
        String file,
        String displayName,
        String model,
        String potionEffect,
        Integer leatherColor,
        Integer fireworkColor,
        String fluid,
        String portal
    ) {
    }

    public record SubstitutionDto(String kind, String state, String id, String namedBy) {
    }

    public record RenderResult(
        String type,
        String id,
        String variantId,
        String file,
        String status,
        int width,
        int height,
        long nonTransparentPixels,
        List<SubstitutionDto> substitutions,
        long durationMs,
        String error
    ) {
    }
}
