package com.hzmct.androidpc.rfid.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 异常记录的 ViewModel
 * 负责在后台线程加载数据，避免阻塞 UI 线程
 */
public class AbnormalViewModel extends AndroidViewModel {

    private final AbnormalLogRepository repository;
    private final ExecutorService executor;

    // LiveData：未读数量
    private final MutableLiveData<Integer> unreadCountLiveData = new MutableLiveData<>(0);

    // LiveData：所有记录
    private final MutableLiveData<List<AbnormalRecord>> allRecordsLiveData = new MutableLiveData<>();

    public AbnormalViewModel(@NonNull Application application) {
        super(application);
        this.repository = new AbnormalLogRepository(application);
        this.executor = Executors.newSingleThreadExecutor();
    }

    /**
     * 获取未读数量的 LiveData
     */
    public LiveData<Integer> getUnreadCount() {
        return unreadCountLiveData;
    }

    /**
     * 获取所有记录的 LiveData
     */
    public LiveData<List<AbnormalRecord>> getAllRecords() {
        return allRecordsLiveData;
    }

    /**
     * 在后台线程刷新未读数
     */
    public void refreshUnreadCount() {
        executor.execute(() -> {
            int count = repository.unreadCount();
            unreadCountLiveData.postValue(count);
        });
    }

    /**
     * 在后台线程加载所有记录
     */
    public void loadAllRecords() {
        executor.execute(() -> {
            List<AbnormalRecord> records = repository.listAll();
            allRecordsLiveData.postValue(records);
        });
    }

    /**
     * 标记所有为已读
     */
    public void markAllRead(Runnable onComplete) {
        executor.execute(() -> {
            repository.markAllRead();
            refreshUnreadCount();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    /**
     * 标记批次为已读
     */
    public void markBatchRead(long batchId, Runnable onComplete) {
        executor.execute(() -> {
            repository.markBatchRead(batchId);
            refreshUnreadCount();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    /**
     * 删除批次
     */
    public void deleteBatch(long batchId, Runnable onComplete) {
        executor.execute(() -> {
            repository.deleteBatch(batchId);
            refreshUnreadCount();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    /**
     * 直接获取 Repository（用于需要同步访问的场景）
     */
    public AbnormalLogRepository getRepository() {
        return repository;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        executor.shutdown();
    }
}
