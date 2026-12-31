# Rifle points: execution plan

> **Status (2026-12-31): approved by the owner, in progress.** The album is in `Drill-Library/album/`, and step 1 is under way. D1 to D6 in [§4](#4-what-the-owner-decides) stand as written there.
> Decided by the owner on 2026-12-30: the models on the Mac are large ones, CVAT is the marking tool, the line from bolt to muzzle gives the direction of the rifle, the butt is marked too but counts less, the whole album is used, and all rifle setups and colors are covered.
> Decided on 2026-12-31, after the owner marked 30 drawn pictures: the muzzle point is where the stock ends, and the bolt point is the middle of the metal part ([§5](#5-how-to-mark)).
> Also on 2026-12-31: Taiwanese student rifles and **sabers** come in, into the drawings and into the marking. A saber has two points: the tip of the blade, and its end at the handguard.
> **Branch:** `rifle_marking`, from `main` at `c856a70`.
> **Comes from:** step 4 of the [order in the angle plan](EXECUTION_PLAN_ANGLES.md#the-order-since-the-evening-of-2026-12-28).

## 1. Goal

The app shall tell how the rifle is held, not only the body. Models need pictures with the rifle marked for that. This plan makes these marks for real
pictures: models suggest, the owner corrects. The app does not change.

**Information that it makes better:** where the rifle or the saber is and which way it points. Today the app tells nothing about it.

**Done when:**

1. All marks are in one COCO Keypoints file. Each says how it was made (by hand, corrected, or accepted from the models), and every flag of the mistake check was looked at.
2. On the test set, the direction from bolt to muzzle is within 10° of the owner's mark in at least 80% of the rifles that the model shows, and it shows at least half.
   This is counted apart for day and night; still, marching and spinning; one person and groups; each rifle setup and color; and the bolt seen or hidden.
   A setup or color with fewer than 30 rifles in the test set is reported, not claimed. Sabers are counted on their own, by the line from handguard to tip.
   Also reported: how far muzzle and bolt are from the marks, in % of the distance between them, and how much the owner's own marks differ when made twice.

The second point measures a model on the Mac, not the phone. It is a direction in the picture, not in space.

## 2. Evidence

Checked on 2026-12-30.

| Fact | Source |
| --- | --- |
| The album has 1,469 photos and 505 videos from 118 days: 2021 to 2023, 2025 and 2026. All but 2 photos are from 2026. Many are bursts: about 940 are left if shots within 2 s count once | The listing of the album. No picture was viewed |
| The videos last 634 minutes, about 1.1 million frames. 494 are 1080p, 9 are 4K, 2 are 720p | The same |
| The app reads camera pictures of 640×480 on a Pixel 8 | [depth.md](../depth.md) |
| At 720p the videos come to about 14 GB and the photos at 2048 px to under 1 GB, going by the size of the files in the drill library. As they were taken (1080p and up, photos up to 6000×4000) they would likely be 60 GB or more | Estimate |
| The drill library has 120 photos and 15 videos from 11 days | Its README |
| The drawings know the rifle: butt and muzzle 1.10 m apart, and a bolt handle | `moves.py`, `render.py` in `simulation/` of the [drill library](../testing.md#drill-test-set) |
| The rifle of the older drawings has **one shape**: a straight stock, dark metal, a closed bolt, no bayonet. The stocks are white, wood or red. All 49,703 of them that show a rifle use it, its bolt handle is **on the wrong side** (left), and it is about 6 pixels long | `rifle_mesh` in `render.py` and `wrender.py`, the job files |
| In that old drawing the knob of the bolt handle is 5.5 cm off the barrel, the place where the handle leaves the rifle 1.2 cm. Over the 73 cm to the muzzle, the line from the knob turns up to 4° as the rifle rolls, from the other place up to 1° | Calculated from `rifle_mesh` |
| When this plan was written, three rounds of 16,200 drawn pictures (480×640) were on disk. The first had 9,450 people with a rifle, and was removed on 2026-12-30: the benchmark does not use it. Each picture is saved with 12 body joints only, so the rifle points have to be calculated from the job files | `job_W00.pkl` there |
| This Mac: Apple M4, 16 GB, 47 GB of free disk, Docker 29.8.2 with 8 GB, Ultralytics 8.4.254. **Whether a pose model trains right on its graphics chip was not tried** | The Mac |
| The free edition of CVAT takes skeletons as a COCO Keypoints file. Its built-in AI labeling and quality screens are paid | [Editions](https://raw.githubusercontent.com/cvat-ai/cvat/develop/README.md), [format](https://docs.cvat.ai/docs/dataset_management/formats/format-coco-keypoints/) |
| **Uploading annotations into CVAT removes the ones that are there**, unless "Append" is chosen in the upload window of 2.87.0 | [Import](https://docs.cvat.ai/docs/dataset_management/import-datasets/), step 1 |
| The pages that were read do not say whether CVAT fills in a 3-point shape between video frames, or how "Occluded" and "Outside" come out in the file | Tried in step 1 ([§6](#6-the-change)) |

**How others do it,** and what this plan takes from them:

| Who | What | Taken over |
| --- | --- | --- |
| [DeepLabCut](https://deeplabcut.github.io/DeepLabCut/docs/standardDeepLabCut_UserGuide.html) | Label about 200 frames, then correct the frames that the model gets wrong, and train again ([paper](https://arxiv.org/abs/1804.03142)) | The rounds, and picking the frames where the model fails |
| [Rhizomatiks](https://research.rhizomatiks.com/s/works/fencing_tracking/en.html), fencing sword tips | Over 200,000 real images and over a million drawn ones | Start from drawings |
| [Meta, SAM 3](https://ai.meta.com/blog/segment-anything-model-3/) | AI checkers clear the easy cases, people work on the failures | Two models check each other |
| [A study of point trackers](https://arxiv.org/html/2506.03868v1), on animals | Evenly spaced marks in a video did better than random ones. The tracker as it came was not reliable | Evenly spaced marks, no tracker without a trial |

SAM 3 itself is not used: its [license](https://raw.githubusercontent.com/facebookresearch/sam3/main/LICENSE) bars uses that trade rules forbid, and names military use and guns among them.

## 3. The rifles

| Setup | What it is | What to watch |
| --- | --- | --- |
| Stub | The rifle alone | |
| Bayonet | A bayonet in front of the muzzle, so the whole rifle looks longer | The muzzle point is where the stock ends, the same with and without a bayonet |
| Boltless | With bayonet and a hollow bolt, or a bolt without its handle | The bolt point is the middle of the metal part, the same with and without a handle |
| M1 | Another rifle, with and without a bayonet: the stock ends 14 cm before the tip, barrel and gas cylinder stick out in front of it, there is no bolt handle | The muzzle point is where the stock ends, **not** the end of the long metal part in front of it |

| Student | The rifle of Taiwanese schools, for men and for women: one long stock without an upper stock, chrome metal, a long metal front end | The muzzle point is where the stock ends, 12 to 13 cm behind the tip. The ring of the tassel is right there |

**Sabers** are marked too (owner, 2026-12-31). Only the line of the blade counts. A tassel is optional on rifles and sabers. In one style of performing it flies with the saber, and it is never a mark.

The stocks and the metal parts come in different colors, and people tape a rifle to make it look different. There may be more setups and colors: the sorting in step 2 finds them.
The owner's [article on the 1903](https://hackmd.io/@Wugur/rJJLPzRNP) names three makers: Drill America (a thick handguard right in front of the bolt),
New Guard America (slimmer, stocks in many colors) and real rifles that no longer fire (more small parts, sights, wood). It also shows a boltless setup without bayonet.

**How the variety gets in:**

1. **Sort first.** Every file gets the tags setup, stock color and metal color, from the owner. Where a whole day has one rifle, one answer does for the day.
2. **Pick by these tags.** Every combination in the album gets frames, and a rare one more than its share.
3. **Change and draw.** The training pictures get other brightness and colors, are turned and blurred. New drawings show bayonets, hollow bolts and other colors, and their marks cost nothing ([below](#the-drawn-rifles)).
   This helps, but it does not replace real pictures: scores count on real pictures only.

### The drawn rifles

The owner asked on 2026-12-30 for rifles with their real parts, because the drawings train the first model. The new ones are measured from the side views in the article:

- **Parts:** stock, handguard, butt plate or rubber pad, receiver, bolt with handle and knob, hollow channel when the bolt is out, trigger and guard, both bands, both sling swivels, nose cap,
  barrel with its bore, sights, tassel ring, tassel, sling with buckles (tight or hanging), tape, bayonet (16 and 10 inch).
- **Setups and colors** are mixed at random, the common ones more often: 15 stock colors, 4 metal finishes, 6 sling colors, 6 tassel colors.
- **How it is held:** fingers close around the stock, some hands cover the bolt, uniforms may wear white gloves. The rifle rolls about its barrel: as the hold asks, and any way in a spin.
- **At the shoulder there is no standard** (owner, 2026-12-30): most people turn the trigger guard inwards, to the neck, with the bolt outwards. Some turn it outwards, some lay the rifle on its side.
  All of them are drawn: 62% inwards, 18% outwards, 10% with the guard to the front, 10% to the back. The shares are a guess, the sorting in step 2 can correct them. A group does it the same way.
- **Edge cases:** smeared spins, a rifle in the air or on the floor, three stacked, an end outside the picture, pointing at the camera, the bolt handle lifted or the bolt drawn back, other people in front, night.
- **The marks** follow [§5](#5-how-to-mark). Whether something covers a point is measured in the scene. **The bolt point is not covered in 61% of the rifles.** At the shoulder it is 47% with the guard inwards and 55% with it outwards,
  because the metal part lies right at the shoulder there. Real pictures will be similar, so the bolt often has to be placed by eye.
- **Size:** 960×1280, twice the older drawings, so that the bolt can be seen.

**What real rifles look like** and how they go together is in the [rifle reference](../rifle_reference.md). The drawn 1903 was compared with it part by part. Two parts were wrong or missing, and are right in every set after `set1`: the rear sight sat on the handguard, and there was no bolt without a handle. New are also the orange end that some new replicas have, and five marbled stock colors of New Guard America.
`set1` was not drawn again: the three points do not depend on these parts. **New kinds of rifles are appended as a set of their own, and training joins the sets** (owner, 2026-12-31).

**The M1** (owner, 2026-12-31) is in [`rifle/m1_model.py`](../../rifle/m1_model.py), in two makes. The replica is measured on the pictures of the [DrillAmerica M1](https://www.glendale.com/drillamerica-m1-garand-replica-rifle/), 1.09 m long.
The real one has the same stock, with a gas cylinder and front sight drawn from sight after a [video of the US Air Force drill team](https://www.youtube.com/watch?v=MmME--2RpbY), not measured.
Half of the M1s carry a bayonet, with a blade of 17, 25 or 41 cm. In the set `m1` that is also half of the replicas, which cannot carry one in reality; later sets give bayonets to the real M1 only. Wood is more common than on the 1903, and the sling is mostly white and tight. The shares are a guess.

**Student rifles** (owner, 2026-12-31) are in [`rifle/student_model.py`](../../rifle/student_model.py), measured on pictures of Taiwanese shops. They come with two metal parts (like the M1, or with a bolt handle), two stocks (nearly straight, or with a pistol grip),
and slings that are often two thin white cords. 42% are as long as the one for men (1.14 m), 25% as the one for women (1.00 m), the rest anything from 0.90 to 1.40 m. White ones never carry a bayonet.

**Lengths** (owner, 2026-12-31): one set draws the 1903 and the M1 from 0.90 to 1.40 m, so that a model does not learn one length. Only the plain wood gets longer or shorter, the metal keeps its size.
The Daisy 1903 is not drawn as a kind of its own, because it is very similar to the others.

**Sabers** are in [`rifle/saber_model.py`](../../rifle/saber_model.py), the ways to hold and spin them in [`rifle/saber_moves.py`](../../rifle/saber_moves.py): at the shoulder, point to the ground, hilt at the face, two people crossing blades, spins of one hand, tosses, and one person with a saber in front of a rank with rifles.
The tassel is usually tied to the end of the handle (owner, 2026-12-31), so 9 in 10 are drawn there and the rest at the handguard. It hangs, or it trails behind a spin. An empty scabbard at the hip is drawn often and **not** marked, because a model could take it for a saber. A saber inside its scabbard is not drawn: the blade cannot be seen, and there is no rule for it yet.

Not drawn: rain, mist and the grain of a dark picture. The people, places and clothes are the simple ones of the older drawings.

## 4. What the owner decides

| | Options | Recommendation |
| --- | --- | --- |
| **D1.** Where are the muzzle and bolt points? | Muzzle: (a) the end of the barrel, (b) where the stock ends. Bolt: (a) where the handle leaves the rifle, (b) the knob at its end, (c) the middle of the metal part | **Decided by the owner on 2026-12-31: muzzle (b), bolt (c).** The end of the barrel is hard to tell from a bayonet, the end of the stock is a clear edge in every setup. Both points lie on the barrel, so their line stays with it as the rifle rolls. The day before it was (a) for both |
| **D2.** What is the test set? | (a) Whole recording days, chosen after the sorting, so that every setup and color is in them. Nothing of these days is trained on. (b) Pictures picked at random | (a). With (b), near-copies are in training and in testing, and the score looks better than it is |
| **D3.** When is a direction right? | (a) Within 10°. (b) Within 15° | (a), as for the angles of the body |
| **D4.** May an AI service see the pictures? | (a) No picture leaves this Mac, and that includes showing one to Claude. Claude works with scripts and numbers, the owner looks. (b) The owner may show single pictures to find a fault | (a). The pictures show other people |
| **D5.** And if the Mac is too slow to train? | (a) Training over night, and a smaller model only if a night is not enough. (b) A rented graphics card, to which the pictures go | (a). The owner wants large models: the more exact their points, the better they teach (§8) |
| **D6.** In which size does the album come? | (a) Videos at 720p, photos at 2048 px: about 14 GB. (b) As taken: likely 60 GB or more, needs an outside disk | (a). It is still twice what the app sees. A file that turns out too coarse to mark can be fetched again as taken |

## 5. How to mark

| Point | Where exactly |
| --- | --- |
| Muzzle | Where the stock ends, at the front of its last band. **Not the tip of the barrel, and not the bayonet** |
| Bolt | The middle of the metal part between the grip and the handguard. **Not the handle and not its knob** |
| M1 | The same three places. Muzzle: the front of the band where the wood ends, 14 cm behind the tip. Bolt: the middle of the metal part on top, just in front of the sight with its two knobs |
| Student rifle | The same three places. Muzzle: where the stock ends and the chrome sleeve starts. Bolt: the middle of the metal part on top |
| **Saber** | **Two points.** Tip: the tip of the blade. Guard: the end of the blade, where it meets the handguard. **Not the end of the handle, and not the tassel** |
| Butt | The middle of the butt plate. Only when it is seen or easy to place: it does not give the direction, and the stock of some rifles drops away from the line of the barrel |

- A picture of the points is in `rifle/guide/where_to_mark.png` in the drill library, for the M1 in `where_to_mark_m1.png`, for student rifles in `where_to_mark_student.png`, and for sabers in `where_to_mark_saber.png`.
- One shape for each rifle, in a video one track for each. A saber gets the shape **saber**. An empty scabbard gets none.
- **In a video, end the track:** after the last mark, set the whole rifle **Outside** (key O). If not, it stays where it was until the end of the video.
- Covered by a hand, a body or another rifle, but one can tell where it is: place it, and set **Occluded** (key Q). A side of the rifle that only faces away does not count as covered. Outside the picture: set **Outside** (key O).
- Smeared by movement: the middle of the smear, **Occluded**.
- A point that cannot be placed: set it **Outside** (CVAT draws all three points at once). If neither muzzle nor bolt can be placed: no shape, and the picture gets the tag "unclear". Such pictures are not trained on.
- **Never swap muzzle and butt**, or tip and guard. It is the worst mistake.

## 6. The change

| Step | What | Who | Done when |
| --- | --- | --- | --- |
| **1. Trial** | Install CVAT, reachable from this Mac only. On one video of the library: make a 3-point shape, see whether CVAT fills it in between frames, how Occluded, Outside, an unmarked point and picture tags come out in the file, and upload that file into a new task. Train a pose model briefly on 200 drawn pictures, on the graphics chip and on the processor, and compare | Claude, the owner tries the marking | The answers and the training time are written here. The size of the model and of its input are chosen |
| **2. The whole album** | Bring it into `Drill-Library/album/` (D6). It can run while step 1 goes on. A script puts one frame of each file into CVAT, day by day, and one for a burst. The owner tags them (§3). Then the test days are chosen | Claude, owner | Every file is here and has its tags, and the test days are listed here |
| **3. Test set** | About 300 frames from the test days, with each setup and color, night and spinning among them; more if a common one has fewer than 30 rifles. Marked from nothing, without suggestions. 50 rifles marked again a week later | Owner | The marks are saved, and the owner's own difference is known |
| **4. First suggester** | Calculate the 3 points for the drawn pictures, and draw the setups and colors that are missing. Train a large YOLO pose model on them (3 points, one class; since the sabers came in two: a saber leaves the third point empty) with turned and blurred pictures | Claude | Its score on the test set is written here. It will be low: it is the start |
| **5. First real round** | About 200 frames from many training days, spread over the setups and colors. The model suggests, the owner corrects, the model trains again | Claude, owner | The new model beats step 4 on the test set |
| **6. More rounds** | Add a second model of another kind: heat maps on a wide cut-out around each person, so that it does not need the first one to find the rifle. Pick the frames where the two disagree, are unsure, or a point jumps. Where they agree closely, accept, and the owner checks 1 in 10, at least 40 in a round. More than 1 in 20 of these wrong: nothing is accepted unseen | Claude, owner | The mark of §1 is reached, or two rounds in a row gain less than 2 points |
| **7. Mistake check** | Split the training days into 5 groups, train on 4, check the 5th, and go round. Flag a direction more than 10° apart, a point further off than 3 times the owner's own difference, swapped ends, a point that jumps, and a muzzle that sits far out compared with bolt and butt (the end of the barrel or of a bayonet). The owner sees the own mark and the model's side by side | Claude, owner | Every flag was looked at |
| **8. Hand-over** | The file of marks, the test set, and a short report: how many and how right for each condition, and how much was accepted unseen | Claude | The status of this plan and the roadmap give the result |

**Step 1 so far** (2026-12-30):

- CVAT 2.87.0 runs at `localhost:8080`, open to this Mac only. Its server and web page are built for Intel chips only, so Docker translates them. With the dashboard and four unused workers stopped, it takes about 1.5 GB after its start and 3.3 GB after a while of use.
- The calculated points sit on the drawn rifles (8 pictures looked at). These were the older drawings, with their bolt on the wrong side. Their script is gone, the new drawings bring their own marks.
- `yolo26n-pose` on the graphics chip, 200 drawn pictures at 640, 8 at a time: 12 s for a round, 20 rounds in under 5 minutes, while the album was downloading. On 50 other drawn pictures it showed 62% of the rifles, 23% of those within 10°. This only shows that training works on the chip.
- `yolo26m-pose`, 8 at a time, took over 8 GB. With CVAT and Docker running, the Mac's 16 GB ran out and training stopped moving. **Large models train with CVAT and Docker stopped, and fewer pictures at a time.**
- **Filling in between video frames works, along straight lines, point by point.** On a drawn spin (15 pictures a second, a median turn of 18° from one to the next), with hand marks 0.67 s apart, the directions in between were 11° to 164° wrong. Calculated from the true points of the same spin: with marks every 0.13 s all filled pictures are within 10°, every 0.2 s 61%, every 0.27 s 10%.
- **A track runs on after its last mark,** frozen, and the file carries it like the rest (§5).
- **"COCO Keypoints" keeps** hidden (Occluded: visibility 1), not marked (Outside: 0), and which pictures were marked by hand and which filled in (`keyframe`). **It loses the tag "unclear"**. "CVAT for images" keeps the tag, but not `keyframe`. The hand-over takes both.
- That file, uploaded into a new task, gives the same marks. A file written by a script, with points for single pictures, comes in as single shapes: this is how the models will suggest.
- A marking task on one video of the library is set up for the owner, 830 frames, picture quality 95. The 3-point shape is [`rifle/cvat_labels.json`](../../rifle/cvat_labels.json).
- The album is in: 1,469 photos and 505 videos (634 minutes), 11.4 GB, none missing.
  On 2026-12-31 the owner added student rifles and sabers: 3,989 photos and 9 videos from ten days, 1.9 GB. It has 5,972 files now, 13.2 GB, none missing.
- **Pictures to mark from the new days** (2026-12-31): [`rifle/pick_frames.py`](../../rifle/pick_frames.py) picked 150 without anyone looking at them. Photos within 10 s count as one scene and give at most one picture, each day gets its share, and scenes without people are left out.
  They are the CVAT task "student rifles and sabers 1", three jobs of 50 pictures with the shapes rifle and saber.
  Which of them show a student rifle, a saber or neither is not known before the owner opens them. Whole days go into the test set (D2), so these are not trained on before the test days are chosen.
- **The owner's try at marking** (2026-12-30): 30 of the new drawings with 36 rifles, whose exact points are known. Half of the marks are within 5.8 pixels for the muzzle, 6.2 for the bolt and 4.6 for the butt,
  in pictures of 960×1280, and the direction is within 5° in 35 of 36. In one spin muzzle and butt were swapped. **Occluded** was not set on 22 points and **Outside** not on 5, so both need a look in the first real round.
- Not done yet: the same training on the processor, and the time of the large models.

**The drawings of step 4 are made** (2026-12-30): `rifle/drawn/set1`, 8,100 pictures in 27 places with 12,335 rifles, 38% with a bayonet, 28% without a bolt, and 666 pictures without a rifle.
A script checked each picture and its marks and found no fault, and about 100 were looked at. One in 12 is kept for validation. A short try shows that a model can learn from them:
`yolo26n-pose`, 1,200 pictures, 6 rounds at 640, 11 minutes on the graphics chip. On 150 other drawings it showed 72% of 240 rifles, 54% of these within 10°.

**The points moved to the owner's rule** (2026-12-31), on the same pictures. The same short training again, on the same pictures: the muzzle is 14.0 cm off instead of 16.2, the bolt 14.0 instead of 16.8 (the median,
measured along the rifle), so a model finds these places a little more easily. The direction did not get better: 50% within 10° instead of 54%, 68% shown instead of 72%. That is within chance for 240 rifles.
The two points are 53 cm apart now instead of 72, so the same error of a point turns the line by about a third more.

**Two sets were appended** (2026-12-31), `set1` stayed as it is:

| Set | Rifles | Pictures | Rifles with labels | With a bayonet | Bolt point not covered |
| --- | --- | --- | --- | --- | --- |
| `set1` | 1903 | 8,100 | 12,335 | 38% | 61% |
| `m1` | M1, half replica, half real | 4,050 | 6,637 | 50% | 53% |
| `set2` | 1903 with the corrected parts, 156 bolts without a handle, five more colors | 2,700 | 4,257 | 40% | 61% |

A script checked the pictures, points and label lines of `m1` and `set2` and flagged 16 rifles for a bend between the points.
All of them point almost at the camera or are smeared by a spin.

**Three more sets were appended** in the night to 2027-01-01, for student rifles, other lengths and sabers:

| Set | What | Pictures | Rifles with labels | Sabers with labels | Rifles with a bayonet | Bolt point not covered |
| --- | --- | --- | --- | --- | --- | --- |
| `student` | Student rifles, 0.90 to 1.40 m, 62% with a tassel | 4,050 | 6,516 | | 29% | 60% |
| `lengths` | 1903 and M1 from 0.90 to 1.40 m | 2,700 | 4,208 | | 45% | 64% |
| `saber` | Sabers, 74% with a tassel, some in front of a rank with rifles | 4,050 | 2,689 | 5,744 | 34% | 85% |

**All six sets together: 25,650 pictures with 36,642 rifles and 5,744 sabers**, one in 13 pictures for validation. `drawn/lengths/data.yaml` joins them.
A script checked the three new sets and found no broken picture and no wrong label line. It flagged 19 rifles for a bend between the points: 18 are seen steeply from the front, behind or above, one is outside its picture and has no label. About 90 pictures were looked at.
The tip of the saber is in the picture and not covered in 85%, the guard not covered in 79%. At night a thin blade is often hard to see even where nothing covers it.
A trial of 41 seconds showed that a model loads all six sets and learns both kinds. **No model was trained on the new sets yet.**

A score on drawings says nothing about real pictures. That needs the test set of step 3.

**The whole album is used, not all of it marked by hand.** Every file is sorted and can be picked. There are about 1.1 million video frames, so frames are chosen, and the models mark more of them as they get better.

**In videos,** mark evenly spaced frames and let CVAT fill in, if step 1 shows that it can. **Only for slow movement:** a spinning rifle can turn 10° or more from one frame to the next,
and filling in along straight lines cuts across the circle. Spins are marked frame by frame. (On the drawn spin, every 4th frame of a 30 fps video would be enough: to be tried on a real one.)

**In every step:**

- Each round is a **new CVAT task**, and the marks are exported first. Nothing is ever uploaded into a task with hand marks.
- Pictures, marks and model weights stay in the drill library. **Nothing of them goes into this repository, which is public**, and neither does the link to the album.
- Each download (CVAT, the starting weights of Ultralytics, the album) is asked for with its size before it starts.

## 7. Blast radius

- **App:** none. No contract and no dependency changes.
- **Repository:** this plan, the [plans index](README.md), the album rule in [testing](../testing.md#drill-test-set), a line in the [roadmap](../../ROADMAP.md), and the code of the tools in [`rifle/`](../../rifle/README.md): the owner asked on 2026-12-30 to install the same setup on another computer. Code only, no picture, mark, weight or album link.
- **New folders:** `Drill-Library/album/`, and `Drill-Library/rifle/` for marks, data, runs and weights. It gets its own git, never pushed, so that old marks can be restored.
- **The Mac:** CVAT in Docker, and the album, 13.2 GB (D6). 79 GB were free on 2026-12-31.
  Memory is the limit: a first version of the picking script loaded 1,900 photos at once and crashed the Mac. It reads one at a time now.
- **Benchmark data** in `simulation/` is read and not changed. New drawings go into `rifle/drawn/`, 2.7 GB.

## 8. Not covered

- **Teaching the phone's models from the large ones.** The owner wants it (2026-12-30): what the large models find on the album teaches the models that run on the phone, for the rifle and possibly for the body joints of
  Pure Vision. A small model learns a large one's mistakes too, so only points that were checked, or that the large models are sure of, teach.
- **Finding the rifle on the phone:** more heat maps in HRNet, or a small model of its own. The large models never go into the app. The phone model will go through the [model benchmark](../model_benchmark.md).
- Teaching the angle models the rifle, and the release of v0.3.1.
- The direction of the rifle in space. A mark in one picture only gives the direction in the picture.

The first three get their own plan, once step 6 has a score.
