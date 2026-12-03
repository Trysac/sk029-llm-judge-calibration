# POSIX awk script for Lite LLM-judge agreement and Cohen's kappa
# Usage: awk -f agree.awk labels.csv judgments.csv

BEGIN {
    FS = ","
    if (ARGC < 3) {
        print "usage: awk -f agree.awk <labels.csv> <judgments.csv>" > "/dev/stderr"
        exit_code = 2
        exit 2
    }
    labels_file = ARGV[1]
    judgments_file = ARGV[2]
    file_idx = 0
    row_in_file = 0
    exit_code = 0
}

FNR == 1 {
    file_idx++
    row_in_file = 1
    next
}

{
    row_in_file++
    gsub(/^[ \t\r]+|[ \t\r]+$/, "", $0)
    if ($0 == "" || substr($0, 1, 1) == "#") next

    id = $1
    crit = $2
    val = $3
    gsub(/^[ \t]+|[ \t]+$/, "", id)
    gsub(/^[ \t]+|[ \t]+$/, "", crit)
    gsub(/^[ \t]+|[ \t]+$/, "", val)

    if (id == "" || crit == "" || val !~ /^-?[0-9]+$/) {
        cur_file = (file_idx == 1) ? labels_file : judgments_file
        printf "%s:%d: ERROR invalid CSV row (missing id, criterion, or integer score)\n", cur_file, FNR > "/dev/stderr"
        exit_code = 2
        exit 2
    }

    key = id SUBSEP crit
    score = val + 0
    if (file_idx == 1) {
        human[key] = score
        human_order[++human_count] = key
    } else if (file_idx == 2) {
        if (!(key in seen_judge)) {
            judge[key] = score
            seen_judge[key] = 1
        }
    }
}

END {
    if (exit_code == 2) exit 2

    n = 0
    exact = 0
    for (i = 1; i <= human_count; i++) {
        k = human_order[i]
        if (k in seen_judge) {
            n++
            h = human[k]
            j = judge[k]
            h_counts[h]++
            j_counts[j]++
            levels[h] = 1
            levels[j] = 1
            if (h == j) exact++
        }
    }

    if (n == 0) {
        printf "%s:1: ERROR no matching (id, criterion) rows\n", judgments_file > "/dev/stderr"
        exit 2
    }

    po = exact / n
    pe = 0.0
    max_h = 0
    max_lvl = ""
    for (lv in levels) {
        hc = (lv in h_counts) ? h_counts[lv] : 0
        jc = (lv in j_counts) ? j_counts[lv] : 0
        pe += (hc / n) * (jc / n)
        if (hc > max_h) {
            max_h = hc
            max_lvl = lv
        }
    }

    if (pe >= 1.0) {
        kappa = (po >= 1.0) ? 1.0 : 0.0
    } else {
        kappa = (po - pe) / (1.0 - pe)
    }

    findings = 0
    if (kappa < 0.60) {
        printf "%s:1: SK029-R01 kappa %.4f is below threshold 0.60 (simple_agreement=%.4f)\n", judgments_file, kappa, po
        findings++
    }
    if (n < 30) {
        printf "%s:1: SK029-R04 sample size %d is below minimum 30 examples\n", labels_file, n
        findings++
    }
    if ((max_h / n) > 0.90) {
        printf "%s:1: SK029-R06 degenerate label distribution (%.1f%% at level %s)\n", labels_file, (max_h * 100.0) / n, max_lvl
        findings++
    }

    if (findings > 0) {
        exit 1
    }
    printf "OK calibrated n=%d simple_agreement=%.4f kappa=%.4f\n", n, po, kappa
    exit 0
}
