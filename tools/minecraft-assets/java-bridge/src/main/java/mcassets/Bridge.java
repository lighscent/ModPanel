package mcassets;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Bridge {

    private static final Gson GSON = new Gson();

    public static void main(String[] args) {
        PrintStream protocol = System.out;
        System.setOut(System.err);

        if (args.length > 0 && args[0].equals("--ping")) {
            protocol.println("{\"ok\":true}");
            return;
        }

        if (args.length != 2) {
            System.err.println("usage: Bridge --ping | catalog <request.json> | render <request.json>");
            System.exit(2);
        }

        String command = args[0];
        Path requestPath = Path.of(args[1]);

        try {
            JsonObject request = JsonParser.parseString(
                Files.readString(requestPath, StandardCharsets.UTF_8)).getAsJsonObject();

            switch (command) {
                case "catalog" -> protocol.println(GSON.toJson(Catalog.build(
                    GSON.fromJson(request, Jobs.CatalogRequest.class))));
                case "render" -> Render.run(GSON.fromJson(request, Jobs.RenderRequest.class), protocol);
                default -> {
                    System.err.println("unknown command: " + command);
                    System.exit(2);
                }
            }
        } catch (Throwable error) {
            error.printStackTrace(System.err);
            System.exit(1);
        }
    }
}
