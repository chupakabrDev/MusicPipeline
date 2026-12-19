package net.cpmusic.pipe.dto;

import com.fasterxml.jackson.annotation.JsonMerge;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import net.cpmusic.pipe.entity.ItemMeta;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ItemMetaRequestDto {
    @PositiveOrZero
    private Integer cutFrom;

    @Positive
    private Integer cutTo;

    @Valid
    @JsonMerge
    private TrackMetaDto user;

    public void applyTo(ItemMeta entity) {
        entity.setCutFrom(cutFrom);
        entity.setCutTo(cutTo);

        var u = entity.getUser();
        u.setTitle(user.getTitle());
        u.setArtist(user.getArtist());
        u.setAlbum(user.getAlbum());
        u.setTrackNumber(user.getTrackNumber());
        u.setGenre(user.getGenre());
        u.setYear(user.getYear());
    }

    public static ItemMetaRequestDto from(ItemMeta entity) {
        var dto = new ItemMetaRequestDto();
        dto.setCutFrom(entity.getCutFrom());
        dto.setCutTo(entity.getCutTo());
        dto.setUser(TrackMetaDto.from(entity.getUser()));
        return dto;
    }
}
