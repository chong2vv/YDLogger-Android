package com.ydlogger.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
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
 * Log preview with search, filter by tag, long-press to copy, and share.
 * Mirrors iOS YDLogPreviewViewController.
 * File parsing runs on a background thread to avoid ANR.
 */
public class YDLogPreviewFragment extends Fragment {

    private static final String ARG_FILE_PATH = "arg_file_path";

    private static final String[] FILTER_OPTIONS = {
            "All Log", "Level Error", "Crash Log", "HTTP Request", "HTTP Error",
            "Level Info", "Level Detail", "Level Debug", "Level Verbose",
            "Function Call", "Forward Call"
    };

    private static final String[] FILTER_KEYS = {
            YDLogService.KEY_ALL_LINES,
            YDLogService.KEY_ERROR,
            YDLogService.KEY_CRASH,
            YDLogService.KEY_REQUEST,
            YDLogService.KEY_REQ_ERR,
            YDLogService.KEY_INFO,
            YDLogService.KEY_DETAIL,
            YDLogService.KEY_DEBUG,
            YDLogService.KEY_VERBOSE,
            YDLogService.KEY_FUNC,
            YDLogService.KEY_FUNC_ERR
    };

    private RecyclerView mRecyclerView;
    private EditText mSearchEdit;
    private View mLoadingView;
    private TextView mTitleView;
    private LogLineAdapter mAdapter;

    private List<String> mAllLines = new ArrayList<>();
    private final List<String> mDisplayLines = new ArrayList<>();
    private Map<String, Object> mParsedData;
    private String mFilePath;
    private String mCurrentFilterKey = YDLogService.KEY_ALL_LINES;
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

        setupStatusBar(view);

        view.findViewById(R.id.iv_back).setOnClickListener(v -> {
            if (getActivity() != null) getActivity().onBackPressed();
        });

        mTitleView = view.findViewById(R.id.tv_title);
        mRecyclerView = view.findViewById(R.id.rv_log_content);
        mSearchEdit = view.findViewById(R.id.et_search);
        mLoadingView = view.findViewById(R.id.tv_loading);
        TextView tvFilter = view.findViewById(R.id.tv_filter);
        TextView tvShare = view.findViewById(R.id.tv_share);

        mRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        mRecyclerView.setItemAnimator(null);
        mAdapter = new LogLineAdapter();
        mRecyclerView.setAdapter(mAdapter);

        mSearchEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                mSearchKeyword = v.getText().toString().trim();
                applyFilter();
                hideKeyboard();
                return true;
            }
            return false;
        });

        tvFilter.setOnClickListener(v -> showFilterDialog());
        tvShare.setOnClickListener(v -> shareLogFile());

        if (getArguments() != null) {
            mFilePath = getArguments().getString(ARG_FILE_PATH);
        }

        updateTitle();
        parseFileAsync();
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

    private void updateTitle() {
        if (mFilePath == null || mTitleView == null) return;
        YDLogService service = YDLog.getService();
        if (service != null) {
            mTitleView.setText(service.getDisplayTitle(mFilePath));
        }
    }

    @SuppressWarnings("unchecked")
    private void parseFileAsync() {
        if (mLoadingView != null) mLoadingView.setVisibility(View.VISIBLE);

        new Thread(() -> {
            YDLogService service = YDLog.getService();
            if (service == null || mFilePath == null) return;

            Map<String, Object> parsed = service.parseLogFile(mFilePath);
            List<String> allLines = new ArrayList<>();
            Object lines = parsed.get(YDLogService.KEY_ALL_LINES);
            if (lines instanceof List) {
                allLines = (List<String>) lines;
            }

            final List<String> finalLines = allLines;
            final Map<String, Object> finalParsed = parsed;

            new Handler(Looper.getMainLooper()).post(() -> {
                if (!isAdded()) return;
                mAllLines = finalLines;
                mParsedData = finalParsed;
                if (mLoadingView != null) mLoadingView.setVisibility(View.GONE);
                applyFilter();
            });
        }).start();
    }

    @SuppressWarnings("unchecked")
    private void applyFilter() {
        mDisplayLines.clear();

        List<String> source;
        if (!YDLogService.KEY_ALL_LINES.equals(mCurrentFilterKey) && mParsedData != null) {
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
        if (!mDisplayLines.isEmpty()) {
            mRecyclerView.scrollToPosition(0);
        }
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
            Toast.makeText(requireContext(),
                    "Cannot share: " + e.getMessage(),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void copyToClipboard(String text) {
        if (!isAdded() || getContext() == null) return;
        ClipboardManager clipboard = (ClipboardManager)
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("log", text));
            Toast.makeText(requireContext(), "Copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void hideKeyboard() {
        if (getActivity() == null || mSearchEdit == null) return;
        InputMethodManager imm = (InputMethodManager)
                getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(mSearchEdit.getWindowToken(), 0);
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
            holder.tvLine.setTextColor(getLineColor(line));

            holder.itemView.setOnLongClickListener(v -> {
                copyToClipboard(line);
                return true;
            });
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
        if (line.length() < 4) return Color.parseColor("#333333");

        String prefix = line.substring(0, 4);
        switch (prefix) {
            case "Erro":
            case "Cras":
            case "ReqE":
                return Color.parseColor("#FF3B30");
            case "ReqA":
                return Color.parseColor("#34C759");
            case "Info":
            case "Moni":
                return Color.parseColor("#007AFF");
            case "Dbug":
                return Color.parseColor("#FF9500");
            case "Verb":
                return Color.parseColor("#8E8E93");
            default:
                return Color.parseColor("#333333");
        }
    }
}
