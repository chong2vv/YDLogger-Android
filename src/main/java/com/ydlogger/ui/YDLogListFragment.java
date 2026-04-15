package com.ydlogger.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ydlogger.R;
import com.ydlogger.YDLog;
import com.ydlogger.core.YDLogService;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Log file list — mirrors iOS YDLogListViewController.
 * Displays all log files sorted by creation time, tapping navigates to preview.
 */
public class YDLogListFragment extends Fragment {

    private RecyclerView mRecyclerView;
    private LogFileAdapter mAdapter;
    private List<String> mLogFiles = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_yd_log_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mRecyclerView = view.findViewById(R.id.rv_log_list);
        mRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new LogFileAdapter();
        mRecyclerView.setAdapter(mAdapter);

        loadFiles();
    }

    private void loadFiles() {
        YDLogService service = YDLog.getService();
        if (service == null) return;

        mLogFiles.clear();
        mLogFiles.addAll(service.getAllLogFiles());
        mAdapter.notifyDataSetChanged();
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

            File file = new File(filePath);
            long sizeKB = file.length() / 1024;
            holder.tvSize.setText(String.format(Locale.US, "%d KB", sizeKB));

            holder.itemView.setOnClickListener(v -> {
                if (!isAdded() || getActivity() == null) return;
                YDLogPreviewFragment preview = YDLogPreviewFragment.newInstance(filePath);
                getActivity().getSupportFragmentManager()
                        .beginTransaction()
                        .replace(getId(), preview)
                        .addToBackStack(null)
                        .commit();
            });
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
