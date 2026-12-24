package fun.c4ebu.watch.app;

import java.io.Serializable;

public class TitleItem implements Serializable {
    public String tmdbId = "";
    public String kpId = "";
    public String imdbId = "";
    public String kind = "movie"; // movie | serial | cartoon | anime | turkish
    public String title = "";
    public String origTitle = "";
    public String description = "";
    public String poster = "";
    public String backdrop = "";
    public String countries = "";
    public String genres = "";
    public String duration = "";
    public String ageRating = "";
    public int year = 0;
    public double rating = 0.0;
    public double imdbRating = 0.0;

    public boolean isSeriesLike() {
        return "serial".equals(kind) || "anime".equals(kind) || "turkish".equals(kind);
    }

    public String getUniqueKey() {
        if (!kpId.isEmpty()) return "kp_" + kpId;
        if (!tmdbId.isEmpty()) return kind + "_" + tmdbId;
        return kind + "_" + title + "_" + year;
    }

    public String getKindLabel() {
        if ("serial".equals(kind)) return "СЕРИАЛ";
        if ("cartoon".equals(kind)) return "МУЛЬТ";
        if ("anime".equals(kind)) return "АНИМЕ";
        if ("turkish".equals(kind)) return "ТУРКИ";
        return "ФИЛЬМ";
    }
}
