/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.ParameterException;
import net.jafama.FastMath;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Command-line bake of the tectonic planet generator: runs the whole pipeline and writes the
 * equirectangular PNGs.
 * <p>
 * Arguments are parsed with JCommander, as in {@code GaiaSkyDesktop}; run with {@code --help}
 * for the full list. Every layer of the reference can be written; with the default
 * {@code --layer all} the tool writes one file per layer, {@code <prefix>_<layer>.png}.
 * <p>
 * The output has {@code res * scale} columns and half as many rows, north at the top, which is
 * the equirectangular layout Gaia Sky textures expect.
 */
public final class TectonicBake {

    /** Layer selection: every map layer, or one of them. */
    public enum LayerSel {
        all, satellite, diffuse, water, elevation, relief, heightmap, plates, age,
        temperature, precipitation, wind, currents, hydrology
    }

    /** Color scheme of the satellite layer. */
    public enum PaletteName { natural, earth, fantasy }

    /** Program CLI arguments. */
    public static class CLIArgs {
        @Parameter(names = {"-h", "--help"}, description = "Show program options and usage information.", help = true, order = 0)
        public boolean help;

        @Parameter(names = {"-s", "--seed"}, description = "Seed of the planet.", order = 1)
        public String seed = "terra-1";

        @Parameter(names = {"-r", "--res"}, description = "Simulation resolution, the width in cells (height is half).", order = 2)
        public int resolution = 512;

        @Parameter(names = {"-n", "--steps"}, description = "Tectonic steps to run, where each step is 2 Myr. Negative runs the whole tectonic span.", order = 3)
        public int steps = -1;

        @Parameter(names = {"-x", "--scale"}, description = "Refinement factor applied to the simulation grid for the output texture. 1 disables refinement.", order = 4)
        public int scale = 2;

        @Parameter(names = {"-l", "--layer"}, description = "Layer to write, or all of them. Each is written to <prefix>_<layer>.png.", order = 5)
        public LayerSel layer = LayerSel.all;

        @Parameter(names = {"-a", "--palette"}, description = "Palette of the satellite layer.", order = 6)
        public PaletteName palette = PaletteName.natural;

        @Parameter(names = {"-o", "--out"}, description = "Output prefix; each layer is written to <prefix>_<layer>.png.", order = 7)
        public String out = "planet";

        @Parameter(names = {"-b", "--bin"}, description = "Also write the raw elevation field, as little-endian float32, to this file.", order = 8)
        public String bin;

        @Parameter(names = {"-d", "--dump"}, description = "Prefix of the per-stage little-endian dumps of the simulation fields.", order = 9)
        public String dump;

        // Plates.

        @Parameter(names = {"-p", "--plates"}, description = "Number of tectonic plates.", order = 10)
        public int plates = 11;

        @Parameter(names = {"-c", "--continental"}, description = "Fraction of the surface covered by continental crust, in percent.", order = 11)
        public float continental = 32f;

        @Parameter(names = {"--sea-level"}, description = "Sea level, in metres.", order = 12)
        public float seaLevel = 0f;

        @Parameter(names = {"--detail"}, description = "Detail amount, in percent.", order = 13)
        public float detail = 55f;

        @Parameter(names = {"--span"}, description = "Tectonic span in Myr before the climate starts.", order = 14)
        public float tectonicSpan = 220f;

        @Parameter(names = {"--plate-speed"}, description = "Plate speed, in percent.", order = 15)
        public float plateSpeed = 50f;

        @Parameter(names = {"--plate-drift"}, description = "Mantle drive of the plates, in percent.", order = 16)
        public float plateDrift = 45f;

        @Parameter(names = {"--breakup"}, description = "Suture weakening and plate break-up, in percent.", order = 17)
        public float breakup = 50f;

        // Mountain building, volcanism, hotspots.

        @Parameter(names = {"-u", "--uplift"}, description = "Mountain building (uplift), in percent.", order = 18)
        public float uplift = 50f;

        @Parameter(names = {"-v", "--volcanism"}, description = "Volcanism: arcs, hotspots chains and their height, in percent.", order = 19)
        public float volcanism = 50f;

        @Parameter(names = {"--hotspots"}, description = "Number of mantle hotspots.", order = 20)
        public int hotspots = 4;

        // Water and erosion.

        @Parameter(names = {"-e", "--erosion"}, description = "Erosion: hillslope, thermal and fluvial strength, in percent.", order = 21)
        public float erosion = 50f;

        @Parameter(names = {"--deposition"}, description = "Sediment deposition, in percent.", order = 22)
        public float deposition = 50f;

        @Parameter(names = {"--river-density"}, description = "River density: which drainage reaches are drawn as rivers, in percent.", order = 23)
        public float riverDensity = 50f;

        // Climate.

        @Parameter(names = {"--moisture"}, description = "Moisture, in percent.", order = 24)
        public float moisture = 55f;

        @Parameter(names = {"--wind"}, description = "Wind strength, in percent.", order = 25)
        public float wind = 100f;

        @Parameter(names = {"--currents"}, description = "Ocean current strength, in percent.", order = 26)
        public float currents = 100f;

        @Parameter(names = {"--temp-offset"}, description = "Global temperature offset, in degrees Celsius.", order = 27)
        public float tempOffset = 0f;

        // Phase switches.

        @Parameter(names = {"--no-climate"}, description = "Skip the climate phase (temperature, wind, precipitation, moisture).", order = 28)
        public boolean noClimate;

        @Parameter(names = {"--no-hydrology"}, description = "Skip the hydrology phase (drainage, lakes, rivers, discharge).", order = 29)
        public boolean noHydrology;

        @Parameter(names = {"--no-erosion"}, description = "Skip erosion (hillslope, thermal and fluvial), in the tectonic steps and after them.", order = 30)
        public boolean noErosion;
    }

    public static void main(String[] args) throws IOException {
        CLIArgs cli = new CLIArgs();
        JCommander jc = JCommander.newBuilder().addObject(cli).build();
        jc.setProgramName("TectonicBake");
        try {
            jc.parse(args);
        } catch (ParameterException e) {
            System.out.println("TectonicBake: " + e.getMessage() + "\n");
            jc.usage();
            System.exit(1);
        }
        if (cli.help) {
            jc.usage();
            return;
        }

        TectonicParams p = new TectonicParams();
        p.seed = cli.seed;
        p.resolution = cli.resolution;
        p.plateCount = cli.plates;
        p.continental = cli.continental;
        p.seaLevel = cli.seaLevel;
        p.detail = cli.detail;
        p.tectonicSpan = cli.tectonicSpan;
        p.plateSpeed = cli.plateSpeed;
        p.plateDrift = cli.plateDrift;
        p.breakup = cli.breakup;
        p.uplift = cli.uplift;
        p.volcanism = cli.volcanism;
        p.hotspots = cli.hotspots;
        p.erosion = cli.erosion;
        p.deposition = cli.deposition;
        p.riverDensity = cli.riverDensity;
        p.moisture = cli.moisture;
        p.windStrength = cli.wind;
        p.currentStrength = cli.currents;
        p.tempOffset = cli.tempOffset;
        p.enableClimate = !cli.noClimate;
        p.enableHydrology = !cli.noHydrology;
        p.enableErosion = !cli.noErosion;

        int steps = cli.steps;
        int scale = FastMath.max(1, cli.scale);
        String prefix = cli.out.endsWith(".png")
                ? cli.out.substring(0, cli.out.length() - 4) : cli.out;
        String bin = cli.bin;
        String dump = cli.dump;
        TectonicRender.Palette pal = switch (cli.palette) {
            case earth -> TectonicRender.EARTH;
            case fantasy -> TectonicRender.FANTASY;
            default -> TectonicRender.NATURAL;
        };

        List<TectonicRender.Layer> layers = new ArrayList<>();
        if (cli.layer == LayerSel.all) {
            layers.addAll(Arrays.asList(TectonicRender.Layer.values()));
        } else {
            layers.add(TectonicRender.Layer.valueOf(cli.layer.name()));
        }

        long t0 = System.nanoTime();
        PlanetState pl = TectonicPipeline.tectonics(p, steps);
        double tTect = (System.nanoTime() - t0) * 1e-9;
        System.out.printf(Locale.ROOT, "tectonics  %.1f s%n", tTect);
        if (dump != null) dumpFloats(dump + "_elev.f32", pl.elev);

        long t1 = System.nanoTime();
        TectonicPipeline.climate(pl);
        double tClim = (System.nanoTime() - t1) * 1e-9;
        System.out.printf(Locale.ROOT, "climate    %.1f s%s%n", tClim,
                pl.params.enableClimate ? "" : " (skipped)");
        if (dump != null) {
            dumpFloats(dump + "_temp.f32", pl.temp);
            dumpFloats(dump + "_precip.f32", pl.precip);
            dumpFloats(dump + "_discharge.f32", pl.discharge);
            dumpFloats(dump + "_sst.f32", pl.sst);
            dumpFloats(dump + "_curU.f32", pl.curU);
            dumpFloats(dump + "_lake.u8", pl.lake);
        }

        long t2 = System.nanoTime();
        PlanetState hi = TectonicPipeline.refine(pl, scale);
        System.out.printf(Locale.ROOT, "refine x%d  %.1f s%n", scale, (System.nanoTime() - t2) * 1e-9);
        if (dump != null) {
            dumpFloats(dump + "_hi_elev.f32", hi.elev);
            dumpFloats(dump + "_hi_temp.f32", hi.temp);
            dumpFloats(dump + "_hi_precip.f32", hi.precip);
            dumpFloats(dump + "_hi_discharge.f32", hi.discharge);
            dumpFloats(dump + "_hi_sst.f32", hi.sst);
            dumpFloats(dump + "_hi_curU.f32", hi.curU);
            dumpFloats(dump + "_hi_curV.f32", hi.curV);
            dumpFloats(dump + "_hi_windU.f32", hi.windU);
            dumpFloats(dump + "_hi_windV.f32", hi.windV);
            dumpFloats(dump + "_hi_age.f32", floats(hi.age));
            dumpFloats(dump + "_hi_owner.f32", floats(hi.plate));
            dumpFloats(dump + "_hi_crust.f32", floats(hi.crust));
            dumpFloats(dump + "_hi_crustAll.f32", floats(hi.crustAll));
            dumpFloats(dump + "_hi_bType.f32", floats(hi.bType));
            dumpFloats(dump + "_hi_bDist.f32", floats(hi.bDist));
            dumpFloats(dump + "_hi_climNoise.f32", hi.climNoise);
            dumpFloats(dump + "_hi_lake.u8", hi.lake);
            dumpFloats(dump + "_hi_river.u8", hi.river);
            dumpFloats(dump + "_hi_biome.u8", hi.biome);
            dumpFloats(dump + "_hi_meta.txt", String.format(Locale.ROOT,
                    "%d %d %.3f %.6f%n", hi.W, hi.H, hi.params.seaLevel, hi.curRef).getBytes());
        }

        /* Layers are independent, so paint them in parallel and write as they come. */
        long t3 = System.nanoTime();
        mkdirs(new File(prefix + "_x.png"));
        List<File> written = new java.util.concurrent.CopyOnWriteArrayList<>();
        layers.parallelStream().forEach(layer -> {
            int[] rgb = TectonicRender.render(hi, layer, pal);
            File f = new File(prefix + "_" + layer.name() + ".png");
            BufferedImage img = toImage(rgb, hi.W, hi.H);
            try {
                ImageIO.write(img, "png", f);
            } catch (IOException e) {
                throw new RuntimeException("Could not write " + f, e);
            }
            written.add(f);
        });
        System.out.printf(Locale.ROOT, "layers     %.1f s%n", (System.nanoTime() - t3) * 1e-9);

        if (bin != null) {
            /* Raw float32 little-endian elevation field, for diffing against the reference. */
            dumpFloats(bin, hi.elev);
        }

        System.out.println(stats(hi, p));
        double[] range = TectonicRender.elevationRange(hi);
        System.out.printf(Locale.ROOT,
                "heightmap 16-bit RG maps %.0f m .. %.0f m, water level %.4f (fraction of range)%n",
                range[0], range[1], TectonicRender.waterLine(hi));
        int k = 0;
        for (TectonicRender.Layer l : layers) {
            if (k++ < 3) {
                System.out.printf(Locale.ROOT, "wrote %s (%d x %d)%n",
                        prefix + "_" + l.name() + ".png", hi.W, hi.H);
            }
        }
        if (layers.size() > 3) {
            System.out.printf(Locale.ROOT, "wrote %d layers as %s_<layer>.png (%d x %d)%n",
                    layers.size(), prefix, hi.W, hi.H);
        }
    }

    /**
     * Copies an RGB buffer into an image. The copy goes through the raster's backing array
     * rather than {@code setRGB} per pixel, which is an order of magnitude faster.
     */
    static BufferedImage toImage(int[] rgb, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] dst = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(rgb, 0, dst, 0, w * h);
        return img;
    }

    /** Summary of the finished planet, also used to compare against the reference. */
    static String stats(PlanetState s, TectonicParams p) {
        int land = 0, rivers = 0, lakes = 0, salt = 0;
        double minE = Double.MAX_VALUE, maxE = -Double.MAX_VALUE;
        double tempSum = 0, precipSum = 0, landPrecipSum = 0;
        int[] biomeCount = new int[Biomes.COUNT];
        for (int i = 0; i < s.N; i++) {
            if (s.elev[i] >= p.seaLevel) land++;
            if (s.river[i] != 0) rivers++;
            if (s.lake[i] == 1) lakes++;
            else if (s.lake[i] == 2) salt++;
            minE = FastMath.min(minE, s.elev[i]);
            maxE = FastMath.max(maxE, s.elev[i]);
            tempSum += s.temp[i];
            precipSum += s.precip[i];
            if (s.elev[i] >= p.seaLevel) landPrecipSum += s.precip[i];
            biomeCount[s.biome[i]]++;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT,
                "seed=%s  res=%dx%d  plates=%d  steps=%d  rifts=%d%n"
                        + "elev [%.0f, %.0f] m  land %.1f%%  mean T %.1f C  mean P %.0f mm  "
                        + "land P %.0f mm%n"
                        + "rivers %.2f%%  lakes %.2f%%  salt flats %.2f%%%n",
                p.seed, s.W, s.H, s.plateCount, s.stepCount, s.riftLog.size(),
                minE, maxE, 100.0 * land / s.N, tempSum / s.N, precipSum / s.N,
                landPrecipSum / FastMath.max(1, land),
                100.0 * rivers / s.N, 100.0 * lakes / s.N, 100.0 * salt / s.N));
        sb.append("biomes:");
        for (int b = 0; b < Biomes.COUNT; b++) {
            if (biomeCount[b] > 0) {
                sb.append(String.format(Locale.ROOT, " %s %.1f%%",
                        names[b], 100.0 * biomeCount[b] / s.N));
            }
        }
        return sb.toString();
    }

    static void dumpFloats(String path, float[] data) throws IOException {
        mkdirs(new File(path));
        try (var os = new java.io.DataOutputStream(new java.io.BufferedOutputStream(
                new java.io.FileOutputStream(path)))) {
            for (float v : data) {
                int bits = Float.floatToIntBits(v);
                os.write(bits & 0xFF);
                os.write((bits >> 8) & 0xFF);
                os.write((bits >> 16) & 0xFF);
                os.write((bits >> 24) & 0xFF);
            }
        }
    }

    /** Widens an int or float field to a float[] for dumping. */
    static float[] floats(int[] data) {
        float[] out = new float[data.length];
        for (int i = 0; i < data.length; i++) out[i] = data[i];
        return out;
    }

    static float[] floats(float[] data) {
        return data;
    }

    static void dumpFloats(String path, byte[] data) throws IOException {
        mkdirs(new File(path));
        try (var os = new java.io.BufferedOutputStream(new java.io.FileOutputStream(path))) {
            os.write(data);
        }
    }

    /** Creates the parent directories of an output file, so nested output paths just work. */
    static void mkdirs(File f) {
        File parent = f.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
    }

    private static final String[] names = {
            "ocean", "ice", "tundra", "boreal", "temp.forest", "temp.rainforest", "grassland", "savanna",
            "hot.desert", "cold.steppe", "trop.forest", "trop.rainforest", "alpine", "snow", "salt.flat",
            "lake", "wetland", "shrubland"};
}
