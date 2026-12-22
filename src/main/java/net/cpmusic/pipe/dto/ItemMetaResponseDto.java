package net.cpmusic.pipe.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import net.cpmusic.pipe.entity.ItemMeta;

/**
 * DTO for {@link net.cpmusic.pipe.entity.ItemMeta}
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ItemMetaResponseDto {

    @JsonProperty("id")
    private Long itemId;

    private Integer cutFrom;

    private Integer cutTo;

    private TrackMetaDto original;

    private TrackMetaDto user;

    public static ItemMetaResponseDto from(ItemMeta entity) {
        var dto = new ItemMetaResponseDto();
        dto.setCutFrom(entity.getCutFrom());
        dto.setCutTo(entity.getCutTo());
        dto.setOriginal(TrackMetaDto.from(entity.getOriginal()));
        dto.setUser(TrackMetaDto.from(entity.getUser()));
        dto.setItemId(entity.getId());

        return dto;
    }

}