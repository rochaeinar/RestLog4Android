package com.erc.log.model;

import com.erc.dal.ExpresionOperator;
import com.erc.dal.Options;
import com.erc.log.DataBase;
import com.erc.log.containers.FILE;
import com.erc.log.helpers.DateHelper;

import java.util.ArrayList;
import java.util.Calendar;

public class FilesModel {


    public static void addFile(String fullPath) {
        FILE file = new FILE();
        file.fullPath = fullPath;
        file.date = System.currentTimeMillis();
        DataBase.getInstance().save(file);
    }

    public static void deleteFile(long id) {
        DataBase.getInstance().remove(FILE.class, id);
    }

    private static ArrayList<FILE> getFiles(ExpresionOperator expresionOperator) {
        Calendar calendar = DateHelper.getEmptyTodaysCalendar();
        calendar.add(Calendar.HOUR, 0);
        calendar.add(Calendar.MINUTE, 0);
        calendar.add(Calendar.SECOND, 0);
        calendar.add(Calendar.MILLISECOND, 0);
        Options options = new Options();
        options.and("date", calendar.getTimeInMillis(), expresionOperator);
        return DataBase.getInstance().getAll(FILE.class, options);
    }

    public static ArrayList<FILE> getFilesToMove() {
        return getFiles(ExpresionOperator.LESS_THAN);
    }

    public static ArrayList<FILE> getFilesToCopy() {
        return getFiles(ExpresionOperator.GREATER_THAN_OR_EQUAL_TO);
    }

    public static ArrayList<FILE> getAllFiles() {
        return DataBase.getInstance().getAll(FILE.class, new Options());
    }

    /**
     * Files tracked as created strictly more than {@code days} ago (by local midnight),
     * regardless of where they currently live. Used to purge files in place - e.g. an
     * app-external destination that is never "moved" elsewhere - without ever touching a
     * file this instance didn't itself create and record.
     */
    public static ArrayList<FILE> getFilesOlderThan(int days) {
        Calendar calendar = DateHelper.getEmptyTodaysCalendar();
        calendar.add(Calendar.DAY_OF_MONTH, days * -1);
        Options options = new Options();
        options.and("date", calendar.getTimeInMillis(), ExpresionOperator.LESS_THAN);
        return DataBase.getInstance().getAll(FILE.class, options);
    }
}
