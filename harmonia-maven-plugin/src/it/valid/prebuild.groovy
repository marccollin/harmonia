// A renderer left by a template that no longer exists.
def stale = new File(basedir, 'target/classes/dev/harmonia/generated/HarmoniaExampleAppCompiled9.class')
stale.parentFile.mkdirs()
stale.text = 'stale'
true
