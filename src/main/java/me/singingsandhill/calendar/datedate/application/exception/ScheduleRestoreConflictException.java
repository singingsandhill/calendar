package me.singingsandhill.calendar.datedate.application.exception;

import org.springframework.http.HttpStatus;

import me.singingsandhill.calendar.common.application.exception.BusinessException;

/** 같은 달에 새 일정이 이미 있어 삭제한 일정을 되돌릴 수 없는 경우. */
public class ScheduleRestoreConflictException extends BusinessException {

    public ScheduleRestoreConflictException(String ownerId, int year, int month) {
        super("SCHEDULE_RESTORE_CONFLICT",
                String.format("Another schedule already exists for owner '%s' in %d/%d", ownerId, year, month),
                HttpStatus.CONFLICT);
    }
}
