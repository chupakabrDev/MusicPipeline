package net.cpmusic.pipe.pipeline;

import net.cpmusic.pipe.entity.SourceType;

public interface MusicPipe {

    boolean supports(SourceType type);

}
