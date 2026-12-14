// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.version;

import java.net.URI;

/** URLs estables de los servicios públicos de Mojang. */
public final class MojangUrls {
    public static final URI VERSION_MANIFEST_V2 =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    public static final URI JAVA_RUNTIME_ALL =
            URI.create("https://launchermeta.mojang.com/v1/products/java-runtime/"
                    + "2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json");
    public static final String RESOURCES_BASE = "https://resources.download.minecraft.net/";

    private MojangUrls() {
    }
}
