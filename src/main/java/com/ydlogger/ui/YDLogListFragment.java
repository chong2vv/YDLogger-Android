package com.ydlogger.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ydlogger.R;
import com.ydlogger.YDLog;
import com.ydlogger.core.YDLogService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Log file list — mirrors iOS YDLogListViewController.
 * Displays all log files sorted by creation time descending.
 * Tapping a row pushes YDLogPreviewFragment via the hosting Activity's back stack.
 */
public class YDLogListFragment extends Fragment {

    private RecyclerView mRecyclerView;
    private TextView mEmptyView;
    private LogFileAdapter mAdapter;
    private final List<String> mLogFiles = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_yd_log_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setupStatusBar(view);

        view.findViewById(R.id.iv_back).setOnClickListener(v -> {
            if (getActivity() != null) getActivity().onBackPressed();
        });

        view.findViewById(R.id.tv_clear_all).setOnClickListener(v -> confirmClearAll());

        mEmptyView = view.findViewById(R.id.tv_empty);
        mRecyclerView = view.findViewById(R.id.rv_log_list);
        mRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        mRecyclerView.addItemDecoration(
                new DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL));
        mAdapter = new LogFileAdapter();
        mRecyclerView.setAdapter(mAdapter);

        loadFiles();
    }

    private void setupStatusBar(View view) {
        View statusBar = view.findViewById(R.id.yd_status_bar);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            ViewGroup.LayoutParams params = statusBar.getLayoutParams();
            params.height = systemBars.top;
            statusBar.setLayoutParams(params);
            return insets;
        });
        view.requestApplyInsets();
    }

    private void loadFiles() {
        YDLogService service = YDLog.getService();
        if (service == null) {
            mEmptyView.setVisibility(View.VISIBLE);
            return;
        }

        new Thread(() -> {
            List<String> files = service.getAllLogFiles();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (!isAdded()) return;
                mLogFiles.clear();
                mLogFiles.addAll(files);
                mAdapter.notifyDataSetChanged();
                mEmptyView.setVisibility(mLogFiles.isEmpty() ? View.VISIBLE : View.GONE);
            });
        }).start();
    }

    private void confirmClearAll() {
        if (!isAdded() || getContext() == null) return;
        new AlertDialog.Builder(requireContext())
                .setTitle("Clear All Logs")
                .setMessage("Delete all log files?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    YDLogService service = YDLog.getService();
                    if (service != null) {
                        new Thread(() -> {
                            service.clearAllLogs();
                            new Handler(Looper.getMainLooper()).post(() -> {
                                if (!isAdded()) return;
                                mLogFiles.clear();
                                mAdapter.notifyDataSetChanged();
                                mEmptyView.setVisibility(View.VISIBLE);
                            });
                        }).start();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void navigateToPreview(String filePath) {
        if (!isAdded() || getActivity() == null) return;

        YDLogPreviewFragment preview = YDLogPreviewFragment.newInstance(filePath);
        int containerId = getId();
        if (containerId == View.NO_ID || containerId == 0) {
            ViewGroup parent = (ViewGroup) requireView().getParent();
            if (parent != null) containerId = parent.getId();
        }
        if (containerId == View.NO_ID || containerId == 0) return;

        getActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(containerId, preview)
                .addToBackStack(null)
                .commit();
    }

    // --- Adapter ---

    private class LogFileAdapter extends RecyclerView.Adapter<LogFileViewHolder> {

        @NonNull
        @Override
        public LogFileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_yd_log_file, parent, false);
            return new LogFileViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull LogFileViewHolder holder, int position) {
            String filePath = mLogFiles.get(position);
            YDLogService service = YDLog.getService();

            String title = service != null ? service.getDisplayTitle(filePath) : filePath;
            holder.tvTitle.setText(title);

            long actualSize = service != null ? service.getActualFileSize(filePath) : 0;
            if (actualSize < 1024) {
                holder.tvSize.setText(String.format(Locale.US, "%d B", actualSize));
            } else {
                holder.tvSize.setText(String.format(Locale.US, "%.1f KB", actualSize / 1024.0));
            }


            holder.itemView.setOnClickListener(v -> navigateToPreview(filePath));
        }

        @Override
        public int getItemCount() {
            return mLogFiles.size();
        }
    }

    private static class LogFileViewHolder extends RecyclerView.ViewHolder {
        TextView tvTitle;
        TextView tvSize;

        LogFileViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tv_log_title);
            tvSize = itemView.findViewById(R.id.tv_log_size);
        }
    }
}
