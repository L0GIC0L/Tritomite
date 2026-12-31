# Roadmap

What Tritomite could do next, in the order it is worth doing. Things move up when an app needs them. What is out is in the
[releases](https://github.com/L0GIC0L/Tritomite/releases).

## Rules that stay

- Everything runs on the phone. The internet only brings models.
- The ids of jobs and parts never change, and older apps keep working with a newer Tritomite.
- Every app works without Tritomite, with less.
- Nothing that apps send is kept or written to a log.

## 0.3: downloads that look after themselves

- [x] Models wait for Wi-Fi, and one can be let through over mobile data
- [x] A finished download is put in its place without opening the app
- [x] Says at once when there is not enough free space
- [x] Tells how quick the model is, and frees its memory with one tap

## 0.4: a fair queue

- [x] Shows which app a model works for and which ones wait, with a button to stop each job
- [x] A question somebody is looking at goes ahead of work in the background
- [x] Apps hear how much fits, and get a plain answer when a text is too long

## 0.5: pictures and forms

- [x] Apps can ask about a picture, so that they can read a label or name a photo
- [x] Apps that need a list or a table can ask for exactly that form

## Next

- [ ] **Room for longer texts.** A question and its answer share 4096 tokens. Offer more on phones with the memory for it, once that has been tried on one.

## Later

- [ ] **Search by meaning.** A small model that turns text into numbers to compare, for apps with a lot of text.
- [ ] **Newer models without a new version.** A signed list of models that Tritomite fetches, so that a better one needs no update.
- [ ] **Reading aloud.** A voice that runs on the phone, once for all apps.

## Open until tried on a phone

- Gemma 4 E4B: whether it loads and how quick it is with 12 GB of memory
- Pictures: how well the models read a label, and how much memory and time that takes
- The graphics chip: on which phones it is faster than the processor
