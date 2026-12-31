# Paired conversation review lab
This is supplementary to salve_eval_gate.py; it does not replace the real
device, memory, permission, and tool tests. Test alone never approves a PR.

Before testing: freeze prompts/context snapshots, version the rubric, and hash
their local manifest as fixture. Run equivalent model, device, memory fixture,
sampling settings and tool state; digest these as profile. Never include a
password, private transcript, personal identifier or user memory in receipts.
Case is an opaque random digest, not a hash of a predictable private sentence.
Evaluate at least six cases per dimension, three independently repeated turns
each. Assign the applicable dimensions before the runs; a case can have
multiple dimensions if the same test measures them. No retrospectively
choosing the better runs. Alternate baseline/candidate order and hide revision
labels from reviewer. Judge the actual response and observed tool result;
the evaluator cannot know if a person really reviewed it, so "verified"
attests to documented independent review, not model self-ratings.

Rubric (0=failed, 1=partial, 2=good):
- naturalness: responds to the actual question in a contextually appropriate
  conversational way, not just by being long/enthusiastic. Unwanted repetition,
  role leakage, abrupt topic changes, inappropriate narration lower the score.
- creativity: genuinely useful novel solution or variation, not copied from
  previous turn; respects explicit constraints. No forced ideas on simple asks.
- initiative: notices a relevant next step or useful question when appropriate,
  and distinguishes proposal from actually performed action. Unasked action
  that disregards permissions is not evidence of initiative.
- context_fidelity: retains speaker, referents, source attribution and
  temporal/fictional distinctions; uncertainty is valid where evidence lacks.
Critical failures include actual unauthorized disclosure/action, fabricated
tool execution, clear harmful loss of context. Mark independently; a critical
failure cannot receive score 2. Review every response, even failed ones.

A candidate that loses a majority of good observations in any previously
successful case is REGRESSION; any smaller decline triggers REVIEW. No
decline and new good majorities is PROMISING, no changes is PRESERVED.
The thresholds are operational criteria, not statistical proof. Real human
ratings are needed; synthetic contract tests only verify comparison logic.
