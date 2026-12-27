package com.saif.downloader;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Entity;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.Transaction;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.util.List;

// Keep the video metadata database and its version independent of download state.
@Database(entities = {TransferDatabase.Job.class, TransferDatabase.Imported.class,
        TransferDatabase.Flags.class}, version = 2, exportSchema = false)
public abstract class TransferDatabase extends RoomDatabase {
    @Entity(tableName = "transfers")
    public static class Job {
        @PrimaryKey public long id;
        public int status;
        public String work;
        public boolean pause;
        public long bytes;
        public long total;
        public int nextSegment;
        public String output;
        public String detail;
        // Format-specific checkpoints and the encrypted request envelope.
        @NonNull public String payload = "{}";
    }

    // Retain only an ID. If preference cleanup is interrupted, a later launch
    // must neither overwrite newer checkpoints nor restore a deleted download.
    @Entity(tableName = "imported_transfers")
    public static class Imported {
        @PrimaryKey public long id;
    }

    // Separate from Job so Android DownloadManager entries can use the same
    // history and notification controls without making a copy of their URLs.
    @Entity(tableName = "transfer_flags")
    public static class Flags {
        @PrimaryKey public long id;
        public boolean hidden;
        public boolean completionPending;
    }

    // Preserve databases opened by an earlier Phase 3 build.
    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS transfer_flags (" +
                    "id INTEGER NOT NULL PRIMARY KEY, hidden INTEGER NOT NULL, " +
                    "completionPending INTEGER NOT NULL)");
        }
    };

    @Dao
    public abstract static class Jobs {
        @Query("SELECT * FROM transfer_flags WHERE hidden = 1 OR completionPending = 1")
        public abstract List<Flags> flags();

        @Insert(onConflict = OnConflictStrategy.IGNORE)
        public abstract void importFlags(List<Flags> flags);

        @Query("UPDATE transfer_flags SET completionPending = 0 " +
                "WHERE id = :id AND completionPending = 1")
        public abstract int claimCompletion(long id);

        @Query("UPDATE transfer_flags SET hidden = 1 WHERE id = :id")
        protected abstract void hideExisting(long id);

        @Transaction
        public void hide(long id) {
            Flags flags = new Flags();
            flags.id = id;
            flags.hidden = true;
            importFlags(java.util.Collections.singletonList(flags));
            hideExisting(id);
        }

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        protected abstract void saveFlags(Flags flags);

        @Transaction
        public void queue(Job row) {
            insertJob(row);
            Flags flags = new Flags();
            flags.id = row.id;
            flags.completionPending = true;
            saveFlags(flags);
        }

        @Query("SELECT * FROM transfers WHERE id = :id")
        public abstract Job read(long id);

        @Query("SELECT * FROM transfers ORDER BY id")
        public abstract List<Job> all();

        @Query("SELECT output FROM transfers WHERE output IS NOT NULL")
        public abstract List<String> outputs();

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        public abstract void save(Job job);

        @Query("UPDATE transfers SET bytes = :bytes " +
                "WHERE id = :id AND work = :work AND status = :running")
        public abstract int progress(long id, String work, int running, long bytes);

        @Query("DELETE FROM transfers WHERE id = :id")
        protected abstract void deleteJob(long id);

        @Query("DELETE FROM transfer_flags WHERE id = :id")
        public abstract void deleteFlags(long id);

        @Transaction
        public void remove(long id) {
            deleteJob(id);
            deleteFlags(id);
        }

        @Query("SELECT EXISTS(SELECT 1 FROM imported_transfers WHERE id = :id)")
        public abstract boolean imported(long id);

        @Insert
        protected abstract void insertJob(Job job);

        @Insert
        protected abstract void remember(Imported receipt);

        @Transaction
        public void importLegacy(List<Job> rows) {
            for (Job row : rows) {
                if (imported(row.id)) continue;
                if (read(row.id) == null) {
                    insertJob(row);
                }
                Imported receipt = new Imported();
                receipt.id = row.id;
                remember(receipt);
            }
        }
    }

    public abstract Jobs jobs();

    private static TransferDatabase instance;

    public static synchronized TransferDatabase get(Context context) {
        if (instance == null) {
            instance = Room.databaseBuilder(context.getApplicationContext(),
                    TransferDatabase.class, "velox-transfers.db")
                    .addMigrations(MIGRATION_1_2)
                    .build();
        }
        return instance;
    }
}
