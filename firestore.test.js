const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_ndstream";
const BOB_UID = "bob_ndstream";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write playlists, favorites, history, or preferences", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection(`users/${ALICE_UID}/playlists`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/favorites`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/history`).get());
  await assertFails(unauth.collection(`users/${ALICE_UID}/preferences`).get());
});

test("Owner can create, list, partially update, and delete playlist source metadata", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const recent = new Date(Date.now() - 1000);

  const ref = alice.collection(`users/${ALICE_UID}/playlists`).doc("src_1");
  await assertSucceeds(ref.set({
    userId: ALICE_UID,
    name: "Ma Playlist IPTV",
    sourceType: "M3U_URL",
    url: "https://example.com/list.m3u8",
    epgUrl: "https://example.com/epg.xml",
    autoRefreshHours: 12,
    itemCount: 150,
    createdAt: past,
    updatedAt: past,
  }));

  await assertSucceeds(alice.collection(`users/${ALICE_UID}/playlists`).get());

  await assertSucceeds(ref.update({
    itemCount: 240,
    updatedAt: recent,
  }));

  // Reject ghost field
  await assertFails(ref.update({
    password: "plaintext-forbidden",
    updatedAt: recent,
  }));

  // Reject immutable createdAt modification
  await assertFails(ref.update({
    createdAt: recent,
    updatedAt: recent,
  }));

  // Reject @DocumentId `id` field in write payload
  await assertFails(alice.collection(`users/${ALICE_UID}/playlists`).doc("src_2").set({
    id: "src_2",
    userId: ALICE_UID,
    name: "Invalid",
    sourceType: "M3U_URL",
    url: "https://example.com/a.m3u",
    autoRefreshHours: 0,
    itemCount: 0,
    createdAt: past,
    updatedAt: past,
  }));

  await assertSucceeds(ref.delete());
});

test("Cross-user access to playlists, favorites, history, and preferences is denied", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${BOB_UID}/favorites/fav_1`).set({
      userId: BOB_UID,
      title: "Chaîne Bob",
      streamUrl: "https://example.com/live.m3u8",
      category: "Actualités",
      mediaType: "LIVE",
      createdAt: past,
      updatedAt: past,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(alice.collection(`users/${BOB_UID}/favorites`).get());
  await assertFails(alice.doc(`users/${BOB_UID}/favorites/fav_1`).get());
  await assertFails(alice.doc(`users/${BOB_UID}/favorites/fav_1`).update({ title: "Hijack" }));
  await assertFails(alice.doc(`users/${BOB_UID}/favorites/fav_1`).delete());
});

test("Owner can manage favorites, playback history, and preferences with strict schema validation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const recent = new Date(Date.now() - 1000);

  await assertSucceeds(alice.doc(`users/${ALICE_UID}/favorites/fav_1`).set({
    userId: ALICE_UID,
    title: "ND Cinéma",
    streamUrl: "https://example.com/movie.mp4",
    category: "Cinéma",
    mediaType: "VOD",
    createdAt: past,
    updatedAt: past,
  }));

  const histRef = alice.doc(`users/${ALICE_UID}/history/hist_1`);
  await assertSucceeds(histRef.set({
    userId: ALICE_UID,
    title: "Documentaire Architecture",
    streamUrl: "https://example.com/doc.mp4",
    mediaType: "VOD",
    positionMs: 120000,
    durationMs: 3600000,
    createdAt: past,
    updatedAt: past,
  }));
  await assertSucceeds(histRef.update({
    positionMs: 245000,
    updatedAt: recent,
  }));

  // Reject future timestamp
  await assertFails(histRef.update({
    positionMs: 260000,
    updatedAt: new Date(Date.now() + 600000),
  }));

  await assertSucceeds(alice.doc(`users/${ALICE_UID}/preferences/settings`).set({
    userId: ALICE_UID,
    parentalEnabled: false,
    dataSaverMode: true,
    customUserAgent: "NDStream/1.0 Android",
    preferredSubtitleLang: "fr",
    legalAccepted: true,
    createdAt: past,
    updatedAt: past,
  }));
});
