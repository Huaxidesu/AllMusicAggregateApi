package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;

import java.io.File;

/**
 * 聚合 API 的共享状态：配置与已装载的子源。
 */
public final class AggregateHolder {

    private static AggregateConfig config = null;

    private AggregateHolder() {
    }

    public static synchronized AggregateConfig getConfig() {
        if (config == null) {
            File basePath = AllMusic.basePath;
            if (basePath == null) {
                basePath = new File("plugins/AllMusic");
            }
            config = AggregateConfig.load(basePath);
        }
        return config;
    }

    public static synchronized void init(File basePath) {
        if (basePath == null) {
            return;
        }
        if (config == null) {
            config = AggregateConfig.load(basePath);
        }
        SourceRegistry.reload(basePath);
    }
}
