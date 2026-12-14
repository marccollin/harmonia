def log = new File(basedir, 'build.log').text
assert log.contains('UNKNOWN_PARAMETER')
assert log.contains('MISSING_PARAMETER')
