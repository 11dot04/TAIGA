# Firebase setup (one time, about ten minutes, free Spark plan, no card)

1. Go to console.firebase.google.com, **Add project**, name it `taiga`. Turn Google Analytics off.
2. In the project, **Add app → Android**. Package name: `app.taiga`. Skip the SHA field. Download `google-services.json`, put it in the repo at `app/google-services.json`, and commit it. (It isn't a secret; the rules are the lock.)
3. **Build → Authentication → Get started → Sign-in method → Anonymous → Enable.**
4. **Build → Firestore Database → Create database.** Pick production mode and a nearby region (asia-south1, Mumbai).
5. Firestore **Rules** tab: paste the contents of `firestore.rules`, press **Publish**.
6. Firestore **Data** tab: **Start collection**, ID `codes`. Add four documents, one per name: Document ID `ARYR`, `ARYK`, `NIKK`, `AYUR`, each with one string field `code` holding that person's secret code (anything, e.g. a word plus digits). Send each friend their own code privately.

Then build as usual. On first open of Plans each phone taps a name and enters that name's code.
A new phone, or a reinstall, claims the name again with the same code and takes it over from the old one.
