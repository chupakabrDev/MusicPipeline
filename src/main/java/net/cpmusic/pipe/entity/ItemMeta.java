package net.cpmusic.pipe.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.proxy.HibernateProxy;

import java.time.Year;
import java.util.Objects;

@Getter
@Setter
@Entity
@Table(name = "item_meta")
public class ItemMeta {
    @Id
    private Long id;

    @OnDelete(action = OnDeleteAction.CASCADE)
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "id")
    private DownloadedItem item;

    @Column(name = "cut_from")
    private Integer cutFrom;

    @Column(name = "cut_to")
    private Integer cutTo;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "title",       column = @Column(name = "original_title")),
            @AttributeOverride(name = "artist",      column = @Column(name = "original_artist")),
            @AttributeOverride(name = "album",       column = @Column(name = "original_album")),
            @AttributeOverride(name = "trackNumber", column = @Column(name = "original_track_number")),
            @AttributeOverride(name = "genre",       column = @Column(name = "original_genre")),
            @AttributeOverride(name = "year",        column = @Column(name = "original_year"))
    })
    private TrackMeta original = new TrackMeta();

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "title",       column = @Column(name = "user_title")),
            @AttributeOverride(name = "artist",      column = @Column(name = "user_artist")),
            @AttributeOverride(name = "album",       column = @Column(name = "user_album")),
            @AttributeOverride(name = "trackNumber", column = @Column(name = "user_track_number")),
            @AttributeOverride(name = "genre",       column = @Column(name = "user_genre")),
            @AttributeOverride(name = "year",        column = @Column(name = "user_year"))
    })
    private TrackMeta user = new TrackMeta();

    public TrackMeta getUser() {
        if (user == null) user = new TrackMeta();
        return user;
    }

    /* ======================== effective meta ======================== */

    public String getEffectiveTitle() {
        return firstNonBlank(getUser().getTitle(), original.getTitle());
    }

    public String getEffectiveArtist() {
        return firstNonBlank(getUser().getArtist(), original.getArtist());
    }

    public String getEffectiveAlbum() {
        return firstNonBlank(getUser().getAlbum(), original.getAlbum());
    }

    public String getEffectiveGenre() {
        return firstNonBlank(getUser().getGenre(), original.getGenre());
    }

    public Integer getEffectiveTrackNumber() {
        var userVal = getUser().getTrackNumber();
        return userVal != null ? userVal : original.getTrackNumber();
    }

    public Year getEffectiveYear() {
        var userVal = getUser().getYear();
        return userVal != null ? userVal : original.getYear();
    }

    public TrackMeta getEffectiveMeta() {
        TrackMeta result = new TrackMeta();
        result.setTitle(getEffectiveTitle());
        result.setArtist(getEffectiveArtist());
        result.setAlbum(getEffectiveAlbum());
        result.setTrackNumber(getEffectiveTrackNumber());
        result.setGenre(getEffectiveGenre());
        result.setYear(getEffectiveYear());
        return result;
    }

    private static String firstNonBlank(String primary, String fallback) {
        return (primary != null && !primary.isBlank()) ? primary : fallback;
    }

    @Getter
    @Setter
    @Embeddable
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrackMeta {
        @Column(name = "title")
        private String title;

        @Column(name = "artist")
        private String artist;

        @Column(name = "album")
        private String album;

        @Column(name = "track_number")
        private Integer trackNumber;

        @Column(name = "genre")
        private String genre;

        @Column(name = "year")
        private Year year;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "(" +
                "id = " + id + ")";
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null) {
            return false;
        }
        Class<?> objectEffectiveClass = o instanceof HibernateProxy proxy ? proxy.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisEffectiveClass = this instanceof HibernateProxy proxy ? proxy.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisEffectiveClass != objectEffectiveClass) {
            return false;
        }
        ItemMeta itemMeta = (ItemMeta) o;
        return getId() != null && Objects.equals(getId(), itemMeta.getId());
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy proxy ? proxy.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}