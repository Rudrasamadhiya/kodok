# Tested apps

These timings were reported by the maintainer in [#20](https://github.com/Rudrasamadhiya/kodok/issues/20) on a Samsung Galaxy A70, using [Android Compose samples](https://github.com/android/compose-samples). The exact Kodok version and sample commits weren't recorded. These are reference timings, not guarantees.

| App | First build | Edit → rebuilt | Known issues |
| --- | ---: | --- | --- |
| Jetchat | 53.5 s | 1 file, 3.5 s | Not reported |
| JetNews | 45.9 s | Not recorded | Not reported |
| Jetsnack | 54.0 s | 1 file, 4.7 s | Not reported |
| Reply | 27.3 s | Not recorded | Not reported |
| JetLagged | 34.2 s | Not recorded | Not reported |

## Add your app

Run `kodok start`, make one edit, and submit a PR with the first-build and rebuild times from the terminal. Include the Kodok version, device, sample commit, and anything that didn't work.
