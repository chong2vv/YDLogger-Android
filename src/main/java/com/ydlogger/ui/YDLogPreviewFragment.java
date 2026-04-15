package com.ydlogger.ui;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ydlogger.R;
import com.ydlogger.YDLog;
import com.ydlogger.core.YDLogService;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Log preview with search, filter by tag, and share — mirrors iOS YDLogPreviewViewController.
 */
public class YDLogPreviewFragment extends Fragment {

    private static final String ARG_FILE_PATH = "arg_file_path";

    private static final String[] FILTER_OPTIONS = {
            "All", "Error", "Crash", "Request", "ReqError",
            "Info", "Detail", "Debug", "Verbose", "Func"
    };

    private static final String[] FILTER_KEYS = {
            null,
            YDLogService.KEY_ERROR,
            YDLogService.KEY_CRASH,
            YDLogService.KEY_REQUEST,
            YDLogService.KEY_REQ_ERR,
            YDLogService.KEY_INFO,
            YDLogService.KEY_DETAIL,
            YDLogService.KEY_DEBUG,
            YDLogService.KEY_VERBOSE,
            YDLogService.KEY_FUNC
    };

    private RecyclerView mRecyclerView;
    private EditText mSearchEdit;
    private LogLineAdapter mAdapter;

    private List<String> mAllLines = new ArrayList<>();
    private List<String> mDisplayLines = new ArrayList<>();
    private Map<String, Object> mParsedData;
    private String mFilePath;
    private String mCurrentFilterKey = null;
    private String mSearchKeyword = "";

    public static YDLogPreviewFragment newInstance(String filePath) {
        YDLogPreviewFragment fragment = new YDLogPreviewFragment();
        Bundle args = new Bundle();
        args.putString(ARG_FILE_PATH, filePath);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_yd_log_preview, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mRecyclerView = view.findViewById(R.id.rv_log_content);
        mSearchEdit = view.findViewById(R.id.et_search);
        TextView tvFilter = view.findViewById(R.id.tv_filter);
        TextView tvShare = view.findViewById(R.id.tv_share);

        mRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new LogLineAdapter();
        mRecyclerView.setAdapter(mAdapter);

        mSearchEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                mSearchKeyword = v.getText().toString().trim();
                applyFilter();
                return true;
            }
            return false;
        });

        tvFilter.setOnClickListener(v -> showFilterDialog());
        tvShare.setOnClickListener(v -> shareLogFile());

        if (getArguments() != null) {
            mFilePath = getArguments().getString(ARG_FILE_PATH);
        }
        parseFile();
    }

    @SuppressWarnings("unchecked")
    private void parseFile() {
        YDLogService service = YDLog.getService();
        if (service == null || mFilePath == null) return;

        mParsedData = service.parseLogFile(mFilePath);
        Object lines = mParsedData.get(YDLogService.KEY_ALL_LINES);
        if (lines instanceof List) {
            mAllLines = (List<String>) lines;
        }

        applyFilter();
    }

    @SuppressWarnings("unchecked")
    private void applyFilter() {
        mDisplayLines.clear();

        List<String> source;
        if (mCurrentFilterKey != null && mParsedData != null) {
            Object indices = mParsedData.get(mCurrentFilterKey);
            if (indices instanceof List) {
                List<Integer> idxList = (List<Integer>) indices;
                source = new ArrayList<>(idxList.size());
                for (int idx : idxList) {
                    if (idx >= 0 && idx < mAllLines.size()) {
                        source.add(mAllLines.get(idx));
                    }
                }
            } else {
                source = mAllLines;
            }
        } else {
            source = mAllLines;
        }

        if (!TextUtils.isEmpty(mSearchKeyword)) {
            String lower = mSearchKeyword.toLowerCase();
            for (String line : source) {
                if (line.toLowerCase().contains(lower)) {
                    mDisplayLines.add(line);
                }
            }
        } else {
            mDisplayLines.addAll(source);
        }

        mAdapter.notifyDataSetChanged();
    }

    private void showFilterDialog() {
        if (!isAdded() || getContext() == null) return;
        new AlertDialog.Builder(requireContext())
                .setTitle("Filter by")
                .setItems(FILTER_OPTIONS, (dialog, which) -> {
                    mCurrentFilterKey = FILTER_KEYS[which];
                    applyFilter();
                })
                .show();
    }

    private void shareLogFile() {
        if (!isAdded() || getContext() == null || mFilePath == null) return;

        try {
            File file = new File(mFilePath);
            android.net.Uri uri = FileProvider.getUriForFile(requireContext(),
                    requireContext().getPackageName() + ".fileprovider", file);

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Share Log"));
        } catch (Exception e) {
            android.widget.Toast.makeText(requireContext(),
                    "Cannot share: " + e.getMessage(),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // --- Adapter ---

    private class LogLineAdapter extends RecyclerView.Adapter<LogLineViewHolder> {

        @NonNull
        @Override
        public LogLineViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_yd_log_line, parent, false);
            return new LogLineViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull LogLineViewHolder holder, int position) {
            String line = mDisplayLines.get(position);
            holder.tvLine.setText(line);

            int color = getLineColor(line);
            holder.tvLine.setTextColor(color);
        }

        @Override
        public int getItemCount() {
            return mDisplayLines.size();
        }
    }

    private static class LogLineViewHolder extends RecyclerView.ViewHolder {
        TextView tvLine;

        LogLineViewHolder(@NonNull View itemView) {
            super(itemView);
            tvLine = itemView.findViewById(R.id.tv_log_line);
        }
    }

    private int getLineColor(String line) {
        if (line.startsWith("Erro") || line.startsWith("Cras") || line.startsWith("ReqE")) {
            return Color.parseColor("#FF3B30");
        }
        if (line.startsWith("ReqA")) {
            return Color.parseColor("#34C759");
        }
        if (line.startsWith("Info") || line.startsWith("Monitor")) {
            return Color.parseColor("#007AFF");
        }
        if (line.startsWith("Dbug")) {
            return Color.parseColor("#FF9500");
        }
        if (line.startsWith("Verb")) {
            return Color.parseColor("#8E8E93");
        }
        return Color.parseColor("#333333");
    }
}
