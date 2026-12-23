# R8 / ProGuard rules every app that takes AssistantKit gets with the AAR (proguard.txt) - no host
# writes a rule of its own for the library.
#
# Today nothing has to be kept: the library reaches no class, field or method by name (no
# reflection, no ServiceLoader, no `getIdentifier`), stores its history under fixed names and keeps
# a host's jobs by their enum names, which R8 leaves untouched. Room finds the generated class of the
# database by its name and brings the rule for it along. Resources are only read through `R`, so
# resource shrinking keeps exactly what is used.
#
# AssistantR8Test fails as soon as the sources start to depend on a name. Whoever adds such code
# writes the rule here, in the same change - and the sample app, built with R8 and resource
# shrinking in its release, proves it on the device.