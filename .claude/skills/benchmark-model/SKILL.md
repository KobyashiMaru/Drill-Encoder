---
name: benchmark-model
description: Run the unified benchmark of Drill Encoder on a new or updated pose or angle model, on accuracy, speed, power and heat, and say whether it fits the phone. Use whenever a model file is added, retrained, converted again or proposed, or when models are compared.
---

# benchmark-model

The process, the marks and the form of a model: `docs/model_benchmark.md`. Do not invent other tests or marks.

1. Downloading a model needs the owner's yes first: file, source, size, licence.
2. Write the card, then run `python3 scripts/model_bench.py NAME --quick`. Stop here if it clearly fails, and say so.
3. Run `python3 scripts/model_bench.py NAME` in the background.
4. Ask the owner before using the phone. Then `--phone`, tell them when to take the cable out and for how long, and `--collect` afterwards.
5. Report the verdict, each mark, the comparison with the reference, and every `NOT COVERED` line. Never call a quick look a result.
6. Do not put the model into the app. That needs a plan and an explicit go.
