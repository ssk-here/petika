# Petika — Test Case Overview

**257 unit tests across 28 suites**, one suite per app section/engine (plus the crash-safe storage core, schema-versioning, and reminder-engine edge cases), all runnable on the JVM with `.\gradlew testDebugUnitTest` (no emulator needed). Real code paths are exercised — real JSON parsing (`org.json` artifact), real AES/PBKDF2 cryptography, deterministic time via injectable `now` parameters. SAF/alarm/biometric wiring is exercised on-device, not here.

Three test categories appear in every data suite:
- **Round-trips** — whatever `serialize()` writes, `parse()` must read back identically (this *is* the app-restart guarantee: serialize = save, parse = the reload on next launch).
- **Legacy/defensive parsing** — older file formats, hand-edited files, and corrupt input must load with safe defaults or fail into the empty-state guard, never crash.
- **Restart semantics** — the app persists only on Save; a process kill mid-edit (mid-note, mid-reminder, mid-expense…) must leave stored JSON byte-identical, while a completed save must be fully durable.

---

## 1. CalendarRepoTest — Calendar section (12 tests)

*Covers `Data/calendar.json`: year-agnostic "MM-dd" keys, multi-note days, optional per-note reminders, two legacy format migrations, date edge cases, restart behavior.*

1. **roundTrip_multipleNotesPerDay** — Two notes on one day (one with a reminder time, one without) plus a second day must reload exactly; the core multi-note-per-day feature.
2. **roundTrip_leapDayKey** — "02-29" is a legal year-agnostic key; a leap-day birthday must persist even though it only fires on leap years.
3. **roundTrip_yearBoundaryDays** — 01-01 and 12-31 coexist as distinct days; guards against any month/day arithmetic mixing the year edges.
4. **roundTrip_noteInEveryMonth** — A note on the 15th of all 12 months yields 12 distinct keys; proves zero-padded month keys never collide.
5. **parse_legacyFullDateSingleObject_migratesToDayKeyList** — v1 files used `"2026-07-12": {object}`; they must silently become `"07-12": [list]` so no early user loses data.
6. **parse_legacyAndModernKeysForSameDay_mergeLists** — A file containing BOTH the legacy and modern key for one day must merge into a single list, losing neither note.
7. **parse_noteWithoutReminder_hasNullReminder** — Absent "reminder" field → `null` → no alarm armed; the optional field stays optional.
8. **serialize_omitsNullReminder** — Reminder-less notes must not write a reminder key at all — keeps the JSON clean for external tools.
9. **roundTrip_unicodeContent** — Emoji, Telugu script, and ₹ in titles/summaries survive byte-exact.
10. **restartMidEdit_storedJsonUnchanged** — App killed while typing a note: the file was never written, so reload returns the exact pre-edit state.
11. **restartAfterSave_editIsDurable** — A saved note (with reminder) fully survives serialize→parse, i.e. process death after Save.
12. **parse_corruptJson_throwsForLoadGuard** — Garbage input throws, which `load()`'s `runCatching` converts to a safe empty state instead of a crash.

## 2. RemindersRepoTest — Reminders section (12 tests)

*Covers `Data/reminders.json`: suites, active ids, and the interval timer whose persisted `nextAt` drives reboot recovery and the Home countdown.*

1. **roundTrip_preservesSuitesActiveIdsAndInterval** — The complete state (two suites, one active, running interval) reloads identically; the master round-trip.
2. **roundTrip_twelveReminderSuite** — A packed 12-reminder suite keeps every time in order; guards list handling at realistic scale.
3. **roundTrip_boundaryTimes** — "00:00" and "23:59" — the day's edges — persist untouched.
4. **roundTrip_unicodeNamesAndLabels** — Emoji/Telugu suite names and labels survive; labels appear verbatim in notifications.
5. **roundTrip_multipleActiveSuites** — Several suites active simultaneously must all stay active after reload.
6. **parse_missingInterval_usesDisabledDefaults** — Files from before the interval feature load with a disabled 30-minute default instead of crashing.
7. **parse_reminderWithoutLabel_defaultsToGenericLabel** — A hand-edited reminder with no label becomes "Reminder"; the alarm still works.
8. **parse_emptyObject_yieldsEmptyState** — `{}` (fresh install) → completely empty state.
9. **parse_orphanActiveId_isPreservedWithoutCrash** — An active id whose suite was deleted still parses; the UI ignores orphans.
10. **restartMidSuiteCreation_storedStateUnchanged** — Killed while composing a new suite: no half-written suite can appear in the file.
11. **rebootRecovery_intervalFieldsSurviveRestart** — `enabled`, `minutes`, `nextAt` all survive — exactly what BootReceiver needs to re-arm after a phone restart.
12. **parse_corruptJson_throwsForLoadGuard** — Corrupt file → throw → load guard → empty state.

## 3. ReminderSchedulerTest — alarm scheduling logic (13 tests)

*Covers the two pure functions every alarm chain depends on, with injected `now` for full determinism.*

1. **suite_picksNextTimeLaterToday** — With times before and after now, the next later-today time (and its label) is chosen.
2. **suite_rollsOverToEarliestTimeTomorrow** — After the last time of the day, the chain rolls to the earliest time tomorrow.
3. **suite_rollsOverAcrossYearBoundary** — At 23:45 on 31 Dec the next fire lands on 1 Jan of the new year — date math survives the year rollover.
4. **suite_timeExactlyNow_isSkippedToAvoidRefireLoop** — A time equal to now is not "after now"; prevents an infinite notify-reschedule-notify loop.
5. **suite_empty_returnsNull** — No reminders → nothing to arm.
6. **suite_invalidTimeStrings_areIgnored** — "25:99" in a hand-edited file is skipped; the valid entry still schedules.
7. **calendar_picksTodayReminderBeforeLaterDates** — A reminder later today beats one tomorrow; returns title+summary for the notification.
8. **calendar_pastTimeToday_rollsOverToNextYear** — A birthday whose time already passed fires next year on the same MM-dd (the year-agnostic promise).
9. **calendar_leapDayReminder_firesOnRealLeapDay** — From mid-2027, a 29-Feb reminder correctly targets 29 Feb 2028.
10. **calendar_leapDayBeyondScanWindow_returnsNullForNow** — Documents the 366-day scan limitation: a leap day >1 year away isn't armed yet (the daily re-scan picks it up later).
11. **calendar_notesWithoutReminders_returnNull** — Plain notes never create alarms.
12. **calendar_multipleRemindersSameDay_earliestUpcomingWins** — Past ones skipped, earliest upcoming chosen among several on one day.
13. **calendar_empty_returnsNull** — Empty calendar → null.

## 4. DashboardLogicTest — Home section (12 tests)

*Covers the "Next reminder" card's source-merging and the countdown formatter.*

1. **nextReminder_nothingArmed_returnsNull** — All sources empty → card shows "None set".
2. **nextReminder_intervalOnly_returnsItsTimestampAndLabel** — A running interval surfaces its exact persisted `nextAt` and "Every 25 min" label.
3. **nextReminder_staleIntervalTimestamp_isIgnored** — A `nextAt` in the past (missed while powered off) must not show a negative countdown.
4. **nextReminder_disabledInterval_isIgnored** — Leftover `nextAt` from before Stop is ignored when disabled.
5. **nextReminder_activeSuite_returnsUpcomingFireWithLabel** — An active suite always yields a future fire with its label.
6. **nextReminder_inactiveSuite_isIgnored** — Suites not switched on contribute nothing.
7. **nextReminder_calendarReminder_returnsFutureFireWithTitle** — A birthday 30 days out surfaces with the note's title.
8. **nextReminder_soonestSourceWins** — Interval in 1 minute beats a calendar reminder 30 days away; the min-merge across sources.
9. **formatCountdown_minutesOnly** — 42 minutes → "in 42m".
10. **formatCountdown_hoursAndMinutes** — 3h15m → "in 3h 15m".
11. **formatCountdown_daysAndHours** — 51h → "in 2d 3h".
12. **restart_recomputedFromPersistedState_matches** — Recomputing from the same persisted state after a restart yields the identical answer — the card is stateless by design.

## 5. TodoRepoTest — TODO section (10 tests)

*Covers `Data/todo.json` and the id-based list transforms behind every checkbox/edit/delete touch.*

1. **roundTrip_preservesTasksAndDoneFlags** — Open and done tasks reload exactly.
2. **roundTrip_preservesInsertionOrder** — Eight tasks keep display order across restarts.
3. **roundTrip_unicodeTaskText** — Telugu/emoji/₹ task text survives.
4. **toggleById_flipsOnlyThatTask** — The checkbox transform (map by id) flips exactly one task; verified through a full persistence cycle.
5. **editById_rewritesOnlyThatTask** — Tap-to-edit rewrites one task's text, neighbors untouched.
6. **deleteById_removesOnlyThatTask** — Trash icon removes exactly one task.
7. **parse_missingDoneFlag_defaultsToFalse** — Hand-written entries default to not-done.
8. **parse_missingId_generatesOne** — Entries without ids get one, so the UI can address them.
9. **parse_emptyObject_yieldsEmptyList** — Fresh file → empty list.
10. **restartMidQuickAdd_storedListUnchanged** — Killed while typing in the quick-add dialog: stored list untouched.

## 6. ExpensesRepoTest — Expenses section (12 tests)

*Covers per-month files in `Vault/Expenses/`: the frozen naming contract, money precision, ordering, dashboard math, restarts.*

1. **fileFor_usesStableYearMonthNaming** — `expenses-2026-07.json` naming is a frozen contract; renaming it would orphan every saved month.
2. **fileFor_allTwelveMonthsDistinctAndSortable** — All 12 months yield distinct names whose string sort equals chronological order.
3. **fileFor_yearRolloverSortsCorrectly** — Dec 2026 < Jan 2027 lexicographically; month chips and history stay ordered across years.
4. **roundTrip_preservesAmountsAndNotes** — Amounts and notes reload exactly.
5. **roundTrip_preservesPaisaPrecision** — ₹99.99 and ₹0.01 don't drift through the double codec.
6. **roundTrip_leapFebruaryDay29** — An expense on 29 Feb 2028 persists; leap-February day numbers are plain data.
7. **roundTrip_monthBoundaryDays** — Day 1 and day 31 (month edges) persist exactly.
8. **serialize_ordersEntriesByDay** — Whatever the insertion order, the file is written day-sorted — tidy for humans and tools.
9. **serialize_embedsMonthIdentifier** — Each file carries `"month": "2026-07"` so a detached file remains self-describing.
10. **monthTotal_sumsReloadedExpenses** — The Home "This month" card's sum (₹148 from ₹100+₹48) verified against reloaded data.
11. **restartMidAdd_monthFileUnchanged** — Killed while typing an amount: the month file is byte-identical.
12. **restartAfterDelete_removalIsDurable** — A deletion survives restart; the removed expense cannot resurrect.

## 7. LinksRepoTest — Links section (10 tests)

*Covers `Data/links.json`: manual and share-sheet-captured links, tags-as-search-keys, edit/delete transforms.*

1. **roundTrip_preservesTagsInOrder** — A link with three tags keeps tag order (displayed as "#recipe #dinner #quick").
2. **roundTrip_urlWithQueryAndFragment** — Shared URLs with `?query&params#fragment` survive character-exact.
3. **roundTrip_unicodeTitleAndTags** — Unicode titles/tags survive; they're search keys.
4. **parse_missingTags_yieldsEmptyList** — Tags are optional; absent → empty list.
5. **roundTrip_preservesLinkOrder** — Insertion order (the display order) is stable.
6. **editById_rewritesOnlyThatLink** — The pencil-icon edit rewrites one link only.
7. **deleteById_removesOnlyThatLink** — The trash-icon delete removes one link only.
8. **parse_emptyObject_yieldsEmptyList** — Fresh file → empty list.
9. **restartMidShareDialog_storedListUnchanged** — Killed with the share-prefilled dialog open: nothing was saved, stored list untouched.
10. **restartAfterSave_linkIsDurable** — A saved shared reel (with tags) reloads intact next launch.

## 8. NotesRepoTest — Notes legacy codec (11 tests)

*Since schema 2, notes are stored one Markdown file per note (see §24 NotesMarkdownTest). These tests pin the legacy `Notes/notes.json` array codec that the schema 1→2 migration reads — colored notes, the updated-date stamp, and the voice-note lifecycle.*

1. **roundTrip_preservesAllFields** — Title, multi-line body, palette color, updated date — all reload exactly.
2. **roundTrip_allPaletteColors** — Every one of the six palette colors persists; the card tint depends on it.
3. **parse_missingColor_usesDefaultPaletteColor** — Color-less notes fall back to the first palette color so the UI can always render.
4. **roundTrip_preservesUnicodeBody** — Emoji/Telugu/₹ bodies survive byte-exact.
5. **roundTrip_updatedDateOnDifferentDays** — Updated stamps on a year-end and a leap-day date persist for the card display.
6. **roundTrip_preservesVoiceNoteAttachment** — A note's voice file reference and display name reload exactly.
7. **renameVoice_persistsNewDisplayName** — Renaming the voice note changes only the display name; the file reference stays stable.
8. **deleteVoice_omitsVoiceKeysEntirely** — After deleting a voice note, no voice keys are written at all — clean JSON.
9. **parse_legacyNoteWithoutVoiceFields_hasNullVoice** — Pre-voice-feature notes load with `voiceFile = null`.
10. **restartMidNoteTaking_storedNotesUnchanged** — *The requested scenario:* killed mid-typing, the draft is lost by design, `notes.json` is untouched, every saved note reloads.
11. **restartAfterSave_noteIsDurable** — A saved note (including its voice attachment) fully survives process death.

## 9. HealthRepoTest — Health section (10 tests)

*Covers `Data/health.json`: per-day partial entries, multi-year history, the weight-delta math.*

1. **roundTrip_fullEntry** — Weight + steps + exercise together reload exactly.
2. **roundTrip_weightOnlyEntry** — Weight-only entries keep steps null / exercise empty.
3. **roundTrip_stepsOnlyEntry** — Steps-only entries keep weight null.
4. **roundTrip_exerciseOnlyEntry** — A rest-day text note persists with both numbers null.
5. **roundTrip_decimalWeightPrecision** — 72.25 kg doesn't drift.
6. **roundTrip_multiMonthAndYearHistory** — Entries across a year boundary (and a 02-29 key) all stay distinct.
7. **dateKeys_sortChronologicallyAsStrings** — The ISO-key string sort = chronological sort contract the history list relies on.
8. **weightDelta_computedFromReloadedHistory** — The "−1.5 kg since previous entry" header math verified from reloaded data.
9. **parse_emptyObject_yieldsEmptyMap** — Fresh file → empty history.
10. **restartMidEntry_storedHistoryUnchanged** — Killed before "Save today": stored history untouched.

## 10. DiaryRepoTest — Diary section (10 tests)

*Covers `Data/diary.json`: one entry per day, month grouping, quick-add append, edits/deletes of past days.*

1. **roundTrip_multipleMonths** — Entries in May/June/July reload exactly — the month-by-month history's source.
2. **roundTrip_yearBoundaryEntries** — 31 Dec and 1 Jan remain two distinct, correctly-keyed entries.
3. **roundTrip_preservesNewlinesFromQuickAdd** — Multi-line entries survive intact.
4. **quickAddAppend_producesSingleTwoLineEntry** — Home's quick-add appends `"\n" + text`; the result reloads as one two-line entry.
5. **roundTrip_unicodeEntry** — Unicode diary text survives.
6. **monthGrouping_keyPrefixIsYearMonth** — The `substring(0,7)` month-header grouping contract on ISO keys.
7. **editPastDay_rewritesOnlyThatDate** — Editing an old entry touches only that date.
8. **deleteDay_keyAbsentAfterReload** — A deleted day's key is truly gone after reload.
9. **parse_emptyObject_yieldsEmptyMap** — Fresh diary → empty map.
10. **restartMidWriting_storedDiaryUnchanged** — Killed mid-sentence: the draft is gone, no stored day corrupted.

## 11. MemoriesRepoTest — Memories section (12 tests)

*Covers `Memories/memories.json`: typed attachments, calendar-edge dates, search/sort contracts, editor restarts.*

1. **roundTrip_allAttachmentTypes** — One memory holding photo, video, voice, file, and inline note reloads exactly.
2. **roundTrip_minimalMemory** — Title + date alone round-trips with clean empty defaults.
3. **roundTrip_edgeDates** — Memories on 29 Feb 2028, 1 Jan, and 31 Dec — the dates the calendar strip must navigate to.
4. **isoDates_sortChronologicallyAsStrings** — Newest/oldest sorting's string-sort contract.
5. **roundTrip_unicodeEverywhere** — Unicode titles/descriptions/tags (all search keys) survive.
6. **noteAttachment_hasInlineTextAndNoFile** — Text notes live inline in the JSON with no backing file.
7. **renameAttachment_keepsFileReference** — Renaming an attachment changes only the display name, never the stored file name.
8. **deleteAttachment_removesOnlyThatOne** — Removing one attachment leaves the rest intact.
9. **parse_unknownAttachmentType_fallsBackToFile** — A future/hand-edited type degrades to FILE instead of crashing the timeline.
10. **parse_emptyObject_yieldsEmptyList** — Fresh feature → empty timeline.
11. **restartMidEditor_storedTimelineUnchanged** — Killed while composing a memory: memories.json untouched.
12. **restartAfterSave_memoryIsDurable** — A saved memory with tags and a photo reloads identically.

## 12. SecureCryptoTest — Secure section (11 tests)

*Real AES-GCM + PBKDF2 on the JVM — the exact code path the app runs.*

1. **encryptDecrypt_roundTripsPlaintext** — Encrypt-then-decrypt returns the plaintext byte-exact.
2. **encryptDecrypt_emptyPlaintext** — An empty secure note encrypts/decrypts without error.
3. **encryptDecrypt_largePayload** — 100 KB round-trips intact.
4. **encrypt_usesFreshIvEveryTime** — Same plaintext twice → different ciphertexts (random IV); no pattern leakage.
5. **decrypt_withWrongKey_throwsInsteadOfReturningGarbage** — Wrong key = GCM auth failure — the "Wrong PIN" detection mechanism.
6. **decrypt_tamperedCiphertext_throws** — A single flipped bit is detected and rejected.
7. **deriveKey_isDeterministicForSamePinAndSalt** — Same PIN + salt always derives the same key — otherwise no one could ever unlock after a restart.
8. **deriveKey_differsAcrossSalts** — Different salts → different keys; defeats rainbow tables across installs.
9. **wrapAndUnwrapDek_restoresExactKey** — The full unlock chain: PIN-key wraps DEK, unwraps it, decrypts the notes.
10. **unwrapDek_withWrongPin_throws** — Unwrapping with the wrong PIN's key throws — the locked screen's error path.
11. **base64Helpers_roundTripBinaryData** — All 256 byte values survive the Base64 text encoding used in secure.txt.

## 13. BackupManagerTest — Zip data section (10 tests)

*The backup filename is load-bearing: display parsing, the same-minute guard, and newest-first ordering all derive from it.*

1. **parseBackupDate_validName_returnsReadableDate** — A well-formed name parses to a label containing year and 24h time (locale-robust assertions).
2. **parseBackupDate_midnightStamp_parses** — A backup at exactly 00:00 parses.
3. **parseBackupDate_realLeapDay_parses** — 29 Feb 2028 (a real leap day) parses.
4. **parseBackupDate_impossibleLeapDay_returnsNull** — 29 Feb 2026 doesn't exist; STRICT resolution rejects it. (This test caught a real bug: the default SMART parser silently shifted it to 28 Feb.)
5. **parseBackupDate_yearEndStamp_parses** — 31 Dec 23:59, the year-boundary stamp, parses.
6. **parseBackupDate_foreignFileName_returnsNull** — User-copied zips in Backups/ return null instead of crashing the list.
7. **parseBackupDate_missingZipSuffix_stillParsesStamp** — Defensive tolerance for a stripped extension.
8. **backupNames_sortLexicographicallyByDate** — String-descending sort = newest-first, across a year boundary.
9. **sameMinuteBackups_haveIdenticalNames** — Two zips in one minute collide by name — the exact mechanism of the "no 2 zips per minute" guard.
10. **adjacentMinuteBackups_haveDifferentNames** — One minute later must NOT be blocked.

## 14. VaultBootstrapTest — Vault section, structure contract (10 tests)

*Freezes the philosophy folder layout; renaming any constant would strand existing users' data.*

1. **internalFolders_containThePhilosophyLayout** — All eight philosophy folders + Data/ are present in the internal set.
2. **folderConstants_areFrozen** — The six folder-name constants modules write into are pinned verbatim.
3. **dataFiles_coverAllCrossModuleJson** — The migration's list of Data/ JSONs matches all six cross-module files.
4. **dataFiles_allJsonSuffixed** — Everything in Data/ is .json — the "point any tool here" promise.
5. **isInternal_protectsSystemFoldersOnly** — System folders protected; user folders ("My Tax Papers") deletable.
6. **isInternal_isCaseSensitive** — A user folder named "documents" is their own, not protected.
7. **internalFolders_allHaveDescriptions** — Every internal folder ships a non-blank vault-index description.
8. **internalFolders_countIsNine** — Exactly nine; additions must be deliberate.
9. **folderNames_areFilesystemSafe** — No folder name contains characters SAF providers reject.
10. **expenseFiles_areNotDataFiles** — Expense months are matched by the `expenses-` prefix rule, not the Data list — pins the migration's routing.

## 15. VaultGateTest — Vault section, mandatory onboarding (3 tests)

*The launch-blocking decision: when must the "Choose vault folder" screen appear?*

1. **freshInstall_requiresSetup** — No stored folder → the gate blocks the app.
2. **afterVersionUpdate_existingAccessibleVault_doesNotPromptAgain** — *Critical:* after an APK update the stored URI + permission survive, so the user goes straight in — never re-prompted.
3. **storedButUnreachableVault_requiresSetupAgain** — Folder deleted / SD removed / permission revoked → setup required again, because saves would silently fail.

## 16. SettingsStoreContractTest — update-persistence contract (4 tests)

*Pins the literals that let an updated APK find the vault + layout chosen by an older version, now spanning two DataStore files (B-8).*

1. **dataStoreFileName_isFrozen** — The DataStore file must stay `"settings"` forever (or ship with a migration).
2. **vaultUriKey_isFrozen** — The preference key must stay `"vault_uri"` forever.
3. **sectionOrderKey_isFrozen** — The sidebar-order key must stay `"section_order"` (a rename loses every user's layout).
4. **secureKeysFileName_isFrozen** — Secure key material lives in its own `"secure_keys"` DataStore file; its name is a contract too.

---

## 17. ReminderSchedulerEdgeTest — alarm engine edge cases (4 tests)

*Pins the tricky scheduling invariants raised in review (P2-1, P2-5).*

1. **sameMinuteSuiteReminders** — Two reminders at the same HH:mm in one suite are handled deterministically (both are legitimate; the chain doesn't drop one silently beyond the documented same-minute rule).
2. **suiteRequestCode_isDeterministic** — The suite→PendingIntent request code is stable across calls (so re-arming targets the same alarm).
3. **suiteRequestCode_distinctForDistinctIds** — Different suite ids map to different request codes over a ~268M space (a collision would cancel another suite's alarm).
4. **dstAndBoundary resolution** — Naive-local scheduling resolves nonexistent spring-forward times via `java.time` gap rules, documented rather than crashing.

## 18. AtomicJsonTest — crash-safe storage core (10 tests)

*The temp-then-rename + quarantine primitives every repo write/load routes through (P0-1/P0-2/P0-4). Uses an in-memory `FileArea` in place of SAF.*

1. **writeAtomic_writesContentAndLeavesNoTempBehind** — A clean write leaves the file and no `.tmp`.
2. **writeAtomic_replacesExistingContent** — Overwrites are complete, no stale bytes.
3. **writeAtomic_failureAtRename_preservesPreviousVersion** — *P0-1 acceptance:* an injected crash at the rename leaves the previous version intact and the new content safe in `.tmp`.
4. **readRecovering_promotesOrphanTempWhenRealMissing** — A crash between delete and rename is recovered by promoting `.tmp`.
5. **readRecovering_dropsStaleTempWhenRealPresent** — A stale partial `.tmp` beside a good file is discarded.
6. **readRecovering_missingFileReturnsNull** — Absent file → null.
7. **loadOrQuarantine_validContentParsesWithoutQuarantine** — Good JSON loads normally.
8. **loadOrQuarantine_corruptContentIsSetAsideNotDestroyed** — *P0-2 acceptance:* garbage is moved to `.corrupt-<stamp>` (bytes preserved) and the section starts empty.
9. **loadOrQuarantine_blankOrMissingReturnsEmptyQuietly** — Blank/absent → empty, no quarantine.
10. **isSidecar_flagsTempAndCorruptFiles** — `.tmp` / `.corrupt-*` are recognized so listings and backups skip them.

## 19. SchemaVersionTest — JSON schema versioning (7 tests)

*Every object-wrapped file carries `"version": 1` so future migrations can shape-sniff by version (P3-10). Map-keyed files (calendar/diary/health) stay unversioned by shape.*

1–6. **todo/links/notes/reminders/memories/expenses_serializerEmbedsVersion** — each serializer writes `"version": 1`.
7. **todo_parserIgnoresVersionField** — parsers read a versioned file back (the field is ignored, not required).

## 20. SectionOrderTest — sidebar reorder rules (8 tests)

*The pure `Section.resolveOrder` that turns a stored order into the drawer order (A-2/A-3).*

1. **resolveOrder_emptyStored_returnsDefault** — no stored order → default layout.
2. **resolveOrder_dropsUnknownIds** — unknown ids are dropped.
3. **resolveOrder_insertsMissingAtDefaultPosition** — a section missing from the stored order returns to its *default* slot (so a v1.1 section lands correctly for users who reordered).
4. **resolveOrder_enforcesPins** — Home pinned first, Settings+About last, regardless of stored order.
5. **resolveOrder_preservesMiddleReordering** — a user's middle order is kept.
6. **resolveOrder_alwaysReturnsAllSections** — the full set always resolves.
7. **encodeDecode_roundTrips** — the comma-joined DataStore encoding round-trips.
8. **decodeOrder_blankIsEmpty** — blank/null → empty.

## 21. BackupNudgeLogicTest — backup reminder decision (6 tests)

*The pure launch-time nudge decision (B-6): all branches of enabled × last-backup-age × last-nudge-gap.*

Covers disabled→never, never-backed-up→nudge, recent-backup→silent, stale-backup→nudge, stale-but-nudged-recently→wait, and gap-elapsed→nudge-again.

## 22. BackupVersioningTest — versioned backups + restore gate (7 tests)

*Filename parsing and the restore version gate (R-1b, R-2b.3).*

Covers parsing the versioned name (`v<code>`), the legacy version-less name (`versionCode = null`), garbage names, STRICT rejection of impossible dates, and the version gate (older/equal → allow, newer → block-with-update, legacy-null → allow).

## 23. NotesMarkdownTest — Notes markdown format (11 tests)

*The current one-file-per-note format: JSON-frontmatter codec + slug.*

Covers full-field round-trip, verbatim multi-line body, strict-JSON frontmatter (valid YAML), voice-omitted-when-absent, malformed/absent-frontmatter → body-only recovery, broken-JSON-frontmatter recovery, and slug rules (basic, empty→"note", unicode→"note", 200-char truncation, identical-titles-differ-by-shortId).

## 24. NotesMigrationTest — Notes schema 1→2 migration (4 tests)

*The pure migration plan (single `notes.json` → one `.md` per note); SAF execution runs on-device.*

Covers three-file production with correct names (including empty-title and unicode-title → `note-<shortId>.md`), content round-tripping back to notes, voice-field preservation, and determinism for resume-after-interruption.

## 25. ChannelCodecTest — chunked channel storage (13 tests)

*The pure placement/lookup/reconcile/migration logic behind channels.*

Covers meta round-trip, zero-padded chunk filenames, the 1 MB boundary (crossing starts a new chunk; an empty current never forces one; a single oversized message gets its own chunk), UTF-8 byte measurement (multibyte), history splitting, binary-search chunk lookup at range edges + miss, the empty-middle-chunk deletion + never-reused-numbering invariant, and reconcile (orphan-file detection, dangling-meta drop, sidecar/meta ignored).

## 26. ChannelPagingTest — lazy load + read-more (7 tests)

*The pure `ChannelPagerState` and grapheme-safe `ReadMore` cut points.*

Covers newest-first load then older-prepend ordering, exhaustion at the beginning, live-append to the newest chunk, empty channel, and read-more cut points that never split a surrogate pair or a combining grapheme (snapped via `BreakIterator`), returning end when the remainder fits.

## 27. CurrenciesTest — display-currency catalog (8 tests)

*The top-20 display currencies for the Expenses screen (B-7c). Display-only — expense JSON stores raw numbers.*

Covers Rupee-first-and-default (`INR`/₹), exactly 20 entries, every entry having a code/symbol/name, unique 3-letter codes, `symbolFor` resolving known codes and falling back to ₹ for unknown/legacy values, the dollar family keeping distinct prefixes (A$/C$/HK$/…), and the dropdown label including symbol + code + name.

---

## Suite totals

| Suite | Tests | Section |
|---|---|---|
| CalendarRepoTest | 12 | Calendar |
| RemindersRepoTest | 12 | Reminders (data) |
| ReminderSchedulerTest | 13 | Reminders (engine) |
| ReminderSchedulerEdgeTest | 4 | Reminders (engine, edge cases: P2-1, P2-5) |
| DashboardLogicTest | 12 | Home |
| TodoRepoTest | 10 | TODO |
| ExpensesRepoTest | 14 | Expenses (incl. edit P3-7, version P3-10) |
| LinksRepoTest | 10 | Links |
| NotesRepoTest | 11 | Notes |
| HealthRepoTest | 10 | Health |
| DiaryRepoTest | 10 | Diary |
| MemoriesRepoTest | 12 | Memories |
| SecureCryptoTest | 11 | Secure |
| SecureFileTest | 8 | Secure (self-contained v2 file) |
| BackupManagerTest | 10 | Zip data |
| VaultBootstrapTest | 10 | Vault (structure) |
| VaultGateTest | 3 | Vault (onboarding) |
| AtomicJsonTest | 10 | Storage core (P0-1/P0-2/P0-4 crash safety) |
| SchemaVersionTest | 7 | Cross-cutting (P3-10 schema versioning) |
| SectionOrderTest | 8 | Settings (A-2/A-3 sidebar order rules) |
| BackupNudgeLogicTest | 6 | Settings (B-6 backup nudge) |
| BackupVersioningTest | 7 | Migration (R-1b filename parse, R-2b version gate) |
| SettingsStoreContractTest | 4 | Cross-cutting (frozen keys across two DataStore files) |
| NotesMarkdownTest | 11 | Notes (frontmatter round-trip, malformed recovery, slug) |
| NotesMigrationTest | 4 | Notes (schema 1→2 migration plan, resume-safe) |
| ChannelCodecTest | 13 | Channels (1 MB boundary, chunk lookup, reconcile, split) |
| ChannelPagingTest | 7 | Channels (lazy-load state, read-more grapheme cut points) |
| CurrenciesTest | 8 | Settings (B-7c top-20 display currencies) |
| **Total** | **257** | |

**What is deliberately NOT covered here** (would require instrumented/emulator tests): Compose UI rendering and touch dispatch, SAF file I/O against a real DocumentsProvider, MediaRecorder/MediaPlayer hardware paths, AlarmManager delivery, BiometricPrompt, and the Android Keystore. The suites above isolate all decision logic *behind* those platform seams, which is where Petika's correctness risk actually lives.
