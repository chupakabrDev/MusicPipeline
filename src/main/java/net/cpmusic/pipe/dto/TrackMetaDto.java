package net.cpmusic.pipe.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import net.cpmusic.pipe.entity.ItemMeta;

import java.time.Year;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TrackMetaDto {
    private static final String NOT_BLANK = ".*\\S.*";

    @Pattern(regexp = NOT_BLANK, message = "must not be blank")
    private String title;
    @Pattern(regexp = NOT_BLANK, message = "must not be blank")
    private String artist;
    @Pattern(regexp = NOT_BLANK, message = "must not be blank")
    private String album;
    @PositiveOrZero
    private Integer trackNumber;
    @Pattern(regexp = NOT_BLANK, message = "must not be blank")
    private String genre;
    private Year year;

    public static TrackMetaDto from(ItemMeta.TrackMeta meta) {
        if (meta == null) return null;
        return new TrackMetaDto(
                meta.getTitle(),
                meta.getArtist(),
                meta.getAlbum(),
                meta.getTrackNumber(),
                meta.getGenre(),
                meta.getYear()
        );
    }
}
