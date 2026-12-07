package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.IMusicApi;
import com.coloryr.allmusic.server.core.music.LyricSave;
import com.coloryr.allmusic.server.core.objs.music.SearchPageObj;
import com.coloryr.allmusic.server.core.objs.music.SongInfoObj;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * B 站音乐源的显式入口。
 * <p>
 * 本类只做转发：所有调用都交给已装载的同名子源，没有任何额外逻辑。
 */
public class ShellBilibiliApi implements IMusicApi {

    private static final String SOURCE = "bilibili";

    private IMusicApi target() {
        return SourceRegistry.get(SOURCE);
    }

    @Override
    public String getId() {
        return SOURCE;
    }

    @Override
    public void reload(File path) {
        AggregateHolder.init(path);
    }

    @Override
    public String getMusicId(String arg) {
        IMusicApi api = target();
        return api == null ? arg : api.getMusicId(arg);
    }

    @Override
    public boolean checkId(String id) {
        IMusicApi api = target();
        return api != null && api.checkId(id);
    }

    @Override
    public SongInfoObj getMusic(String id, String player, boolean isList) {
        IMusicApi api = target();
        return api == null ? null : api.getMusic(id, player, isList);
    }

    @Override
    public SearchPageObj search(String[] args) {
        IMusicApi api = target();
        return api == null ? null : api.search(args);
    }

    @Override
    public String getPlayUrl(String id) {
        IMusicApi api = target();
        return api == null ? null : api.getPlayUrl(id);
    }

    @Override
    public Map<String, String> getPlayHeaders(String id, String url) {
        return SourceRegistry.forwardPlayHeaders(target(), id, url);
    }

    @Override
    public List<String> getPlayBackupUrls(String id) {
        return SourceRegistry.forwardPlayBackupUrls(target(), id);
    }

    @Override
    public LyricSave getLyric(String id) {
        IMusicApi api = target();
        if (api == null) {
            return new LyricSave();
        }
        LyricSave lyric = api.getLyric(id);
        return lyric == null ? new LyricSave() : lyric;
    }

    @Override
    public void setList(String id, Object sender) {
        IMusicApi api = target();
        if (api != null) {
            api.setList(id, sender);
        }
    }

    @Override
    public boolean isBusy() {
        IMusicApi api = target();
        return api != null && api.isBusy();
    }

    @Override
    public void command(Object sender, String name, String[] args) {
        IMusicApi api = target();
        if (api != null) {
            api.command(sender, name, args);
        }
    }

    @Override
    public List<String> tab(Object sender, String name, String[] args) {
        IMusicApi api = target();
        return api == null ? java.util.Collections.emptyList() : api.tab(sender, name, args);
    }
}
