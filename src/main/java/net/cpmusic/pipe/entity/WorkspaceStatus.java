package net.cpmusic.pipe.entity;

public enum WorkspaceStatus {
    IDLE, // пустой
    BUSY,  // работает
    READY, // все сделал
    COMMITTING, // в процессе сохранения результат
    CANCELLING // в процессе отмены результата
}
