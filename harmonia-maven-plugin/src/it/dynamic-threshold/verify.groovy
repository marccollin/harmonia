def log = new File(basedir, 'build.log').text
assert log.contains('DYNAMIC_COVERAGE_EXCEEDED')
assert log.contains('maximum 10%')
