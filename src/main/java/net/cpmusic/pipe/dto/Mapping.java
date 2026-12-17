package net.cpmusic.pipe.dto;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Workspace;

public class Mapping {

    public static LinkDataDto toLinkDataDto(DownloadLinkData downloadLinkData) {
        return new LinkDataDto(downloadLinkData.getId(), downloadLinkData.getDownloadLink());
    }

    public static WorkspaceDto toWorkspaceDto(Workspace workspace) {
        return new WorkspaceDto(workspace.getId(), workspace.getOwner());
    }

}