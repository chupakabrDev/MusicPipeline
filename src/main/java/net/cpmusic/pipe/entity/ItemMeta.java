package net.cpmusic.pipe.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Year;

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