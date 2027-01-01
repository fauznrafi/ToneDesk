const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function futureDate(offsetMs = 60000) {
  return new Date(Date.now() + offsetMs);
}

function validProfile(userId, overrides = {}) {
  const ts = pastDate(10000);
  return {
    userId,
    displayName: "Eren",
    favoriteTrackIds: ["track_1", "track_2"],
    lyricsDisplayBehavior: "ALWAYS_SHOW",
    lyricsProviderMode: "AUTO",
    manualLyricsProvider: "LRCLIB",
    romanizationEnabled: true,
    translationIdEnabled: false,
    lyricsOffsetMs: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validPlaylist(userId, overrides = {}) {
  const ts = pastDate(10000);
  return {
    userId,
    name: "Late Night Hi-Res",
    trackIds: ["track_1", "track_2"],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validSavedLyric(userId, overrides = {}) {
  const ts = pastDate(10000);
  return {
    userId,
    trackTitle: "Night Dancer",
    artistName: "imase",
    albumName: "POP CUBE",
    provider: "LRCLIB",
    synced: true,
    payload: "[00:01.00] どうでもいいような夜だけど",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied on all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("pl_1")
      .set(validPlaylist(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("savedLyrics").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("savedLyrics")
      .doc("lyr_1")
      .set(validSavedLyric(ALICE_UID))
  );
});

test("Owner can create, read, and partially update user profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfile(ALICE_UID)));
  await assertSucceeds(profileRef.get());
  await assertFails(aliceDb.collection("users").get()); // Blanket list forbidden

  await assertSucceeds(
    profileRef.update({
      favoriteTrackIds: ["track_1", "track_3"],
      lyricsOffsetMs: -500,
      updatedAt: pastDate(1000),
    })
  );

  // Reject ghost field, future timestamp, invalid offset, and immutable createdAt change
  await assertFails(profileRef.update({ isAdmin: true, updatedAt: pastDate(500) }));
  await assertFails(profileRef.update({ updatedAt: futureDate() }));
  await assertFails(profileRef.update({ lyricsOffsetMs: 25000, updatedAt: pastDate(500) }));
  await assertFails(
    profileRef.update({ createdAt: pastDate(500), updatedAt: pastDate(500) })
  );
});

test("Cross-user access is strictly blocked for profiles, playlists, and lyrics", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfile(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("playlists")
      .doc("pl_bob")
      .set(validPlaylist(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("savedLyrics")
      .doc("lyr_bob")
      .set(validSavedLyric(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hijack", updatedAt: pastDate(1000) })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("playlists").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("playlists").doc("pl_bob").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("savedLyrics").doc("lyr_bob").delete()
  );
});

test("Owner playlists CRUD enforces schema, @DocumentId absence, and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const playlistsCol = aliceDb.collection("users").doc(ALICE_UID).collection("playlists");

  // Empty collection list must succeed without reading existing()
  await assertSucceeds(playlistsCol.get());

  await assertSucceeds(playlistsCol.doc("pl_abc123").set(validPlaylist(ALICE_UID)));
  await assertSucceeds(playlistsCol.get());
  await assertSucceeds(
    playlistsCol.doc("pl_abc123").update({
      name: "Evening FLAC",
      trackIds: ["track_1"],
      updatedAt: pastDate(1000),
    })
  );

  // Reject spoofed userId, @DocumentId "id" key, empty name, invalid document ID
  await assertFails(playlistsCol.doc("pl_bad_uid").set(validPlaylist(BOB_UID)));
  await assertFails(
    playlistsCol.doc("pl_with_id").set({ ...validPlaylist(ALICE_UID), id: "pl_with_id" })
  );
  await assertFails(playlistsCol.doc("pl_empty_name").set(validPlaylist(ALICE_UID, { name: "" })));
  await assertFails(playlistsCol.doc("bad id!").set(validPlaylist(ALICE_UID)));

  await assertSucceeds(playlistsCol.doc("pl_abc123").delete());
});

test("Owner savedLyrics CRUD enforces provider enum, payload bounds, and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const lyricsCol = aliceDb.collection("users").doc(ALICE_UID).collection("savedLyrics");

  await assertSucceeds(lyricsCol.get());
  await assertSucceeds(lyricsCol.doc("lyr_night_dancer").set(validSavedLyric(ALICE_UID)));
  await assertSucceeds(
    lyricsCol.doc("lyr_night_dancer").update({
      payload: "[00:01.00] Updated line",
      synced: true,
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    lyricsCol.doc("lyr_bad_provider").set(validSavedLyric(ALICE_UID, { provider: "UNKNOWN" }))
  );
  await assertFails(
    lyricsCol.doc("lyr_empty_payload").set(validSavedLyric(ALICE_UID, { payload: "" }))
  );
  await assertFails(
    lyricsCol.doc("lyr_night_dancer").update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(lyricsCol.doc("lyr_night_dancer").delete());
});
