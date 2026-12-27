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
import java.util.List;

// Keep the video metadata database and its version independent of download state.
@Database(entities = {TransferDatabase.Job.class, TransferDatabase.Imported.class},
        version = 1, exportSchema = false)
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

    @Dao
    public abstract static class Jobs {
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
        public abstract void remove(long id);

        @Query("SELECT EXISTS(SELECT 1 FROM imported_transfers WHERE id = :id)")
        public abstract boolean imported(long id);

        @Insert
        protected abstract void insertLegacy(Job job);

        @Insert
        protected abstract void remember(Imported receipt);

        @Transaction
        public void importLegacy(List<Job> rows) {
            for (Job row : rows) {
                if (imported(row.id)) continue;
                if (read(row.id) == null) {
                    insertLegacy(row);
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
                    TransferDatabase.class, "velox-transfers.db").build();
        }
        return instance;
    }
}
