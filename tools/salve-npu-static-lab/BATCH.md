# Independent recurrent state batches

The fixed sizes 1, 8, 32 and 128 use the same trained weights and independent input rows. CPU parity is checked over mixed, increment-only and carry-only trajectories, 1,000 turns each. Compare exact integer ground truth and FP32 output, and report end-to-end CPU median per call and per row. This is not a physical HTP performance claim. Do not mix temporally dependent states or replace Salve's production runtime. Only exact candidates advance to separate Galaxy HTP tests.
