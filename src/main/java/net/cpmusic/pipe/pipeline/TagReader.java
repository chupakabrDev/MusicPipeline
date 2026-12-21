package net.cpmusic.pipe.pipeline;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.entity.ItemMeta;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import net.cpmusic.pipe.repository.ItemMetaRepository;
import net.cpmusic.pipe.service.WorkspaceService;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.TagException;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.Year;
import java.time.format.DateTimeParseException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
@RequiredArgsConstructor
public class TagReader implements ITagReader {

    private final WorkspaceService workspaceService;

    private final ItemMetaRepository itemMetaRepository;
    private final DownloadedItemRepository downloadedItemRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;

    private final ExecutorService readExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final ExecutorService persistExecutor = Executors.newFixedThreadPool(4);

    private final TransactionTemplate transactionTemplate;

    @Override
    @NonNull
    public CompletableFuture<IDownloader.@NonNull Downloaded> read(IDownloader.@NonNull Downloaded downloaded) {
        return CompletableFuture
                .supplyAsync(() -> readTrackMeta(downloaded), readExecutor)
                .thenApplyAsync(trackMeta -> {
                    saveMeta(downloaded, trackMeta);
                    return downloaded;
                }, persistExecutor);
    }

    private ItemMeta.TrackMeta readTrackMeta(IDownloader.Downloaded downloaded) {
        try {
            var audioFile = AudioFileIO.read(downloaded.file().toFile());
            var tag = audioFile.getTag();

            return new ItemMeta.TrackMeta(
                    field(tag, FieldKey.TITLE),
                    field(tag, FieldKey.ARTIST),
                    field(tag, FieldKey.ALBUM),
                    parseTrackNumber(field(tag, FieldKey.TRACK)),
                    field(tag, FieldKey.GENRE),
                    parseYear(field(tag, FieldKey.YEAR))
            );
        } catch (CannotReadException | TagException | InvalidAudioFrameException
                 | ReadOnlyFileException | IOException e) {
            throw new PipeException("cannot read tags from file " + downloaded.downloadedId(), e);
        }
    }

    private void saveMeta(IDownloader.Downloaded downloaded, ItemMeta.TrackMeta trackMeta) {
        var id = downloaded.downloadedId();

        var entity = transactionTemplate.execute(_ -> {
            if (downloadLinkDataRepository.findForShareById(id).isEmpty())
                throw new CancellationException("link deleted");

            var item = new ItemMeta();
            item.setItem(downloadedItemRepository.getReferenceById(id));
            item.setOriginal(trackMeta);

            return itemMetaRepository.save(item);
        });
        workspaceService.onItemProcessed(downloaded.prev().prev().wsId(), entity);
    }

    private static String field(Tag tag, FieldKey key) {
        return tag != null ? tag.getFirst(key) : null;
    }

    /** Поддерживает форматы "5" и "5/12". */
    private static Integer parseTrackNumber(String raw) {
        if (raw == null || raw.isBlank())
            return null;

        try {
            return Integer.parseInt(raw.split("/")[0].trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Поддерживает форматы "2021" и "2021-05-14". */
    private static Year parseYear(String raw) {
        if (raw == null || raw.length() < 4)
            return null;

        try {
            return Year.parse(raw.substring(0, 4));
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
