"""Validates classes in the deployed jar have a max java language level.

Usage:
  python validate-jar-language-level.py <jar-file> <max-java-language-level>
"""

import struct
import sys
import tempfile
import zipfile


_CLASS_FILE_MAGIC = b'\xca\xfe\xba\xbe'


def main(argv):
  if len(argv) > 3:
    raise ValueError(
        'Expected only two arguments but got {0}'.format(len(argv))
    )

  jar_file, expected_language_level = argv[-2:]
  print(
      'Processing {0} with expected language level {1}...'.format(
          jar_file,
          expected_language_level
      )
  )
  if jar_file.endswith('.jar'):
    invalid_entries = _invalid_language_level(jar_file, expected_language_level)
  elif jar_file.endswith('.aar'):
    with tempfile.TemporaryDirectory() as dirpath:
      with zipfile.ZipFile(jar_file, 'r') as zip_file:
        class_file = zip_file.extract('classes.jar', dirpath)
        invalid_entries = _invalid_language_level(
            class_file,
            expected_language_level
        )
  else:
    raise ValueError('Invalid jar file: {0}'.format(jar_file))

  if invalid_entries:
    raise ValueError(
        'Found invalid entries in {0} that do not match the expected java'
        ' language level ({1}):\n    {2}'.format(
            jar_file, expected_language_level, '\n    '.join(invalid_entries)
        )
    )


def _invalid_language_level(jar_file, expected_language_level):
  """Returns a list of jar entries with invalid language levels."""
  expected_version = int(expected_language_level)
  invalid_entries = []
  max_found = None
  with zipfile.ZipFile(jar_file, 'r') as zip_file:
    class_infolist = [
        info for info in zip_file.infolist()
        if (
            not info.is_dir()
            and info.filename.endswith('.class')
            and not is_shaded_class(info.filename)
        )
    ]
    num_classes = len(class_infolist)
    for info in class_infolist:
      class_language_level = _read_class_language_level(zip_file, info)
      if max_found is None or class_language_level > max_found:
        max_found = class_language_level
      if class_language_level != expected_version:
        invalid_entries.append(
            '{0}: {1}'.format(info.filename, class_language_level)
        )

  if num_classes:
    print(
        '  Checked {0} classes (max language level: {1}).'.format(
            num_classes, max_found
        )
    )
  else:
    print('  Checked 0 classes.')
  return invalid_entries


def _read_class_language_level(zip_file, info):
  """Returns the JVM classfile major version for a jar entry.

  Inspects the binary classfile header directly rather than invoking javap per
  class, which is much faster across thousands of class entries.

  Args:
    zip_file: Open ZipFile containing the class entry.
    info: ZipInfo for the class entry to inspect.
  """
  with zip_file.open(info) as class_file:
    header = class_file.read(8)
  if len(header) < 8 or header[:4] != _CLASS_FILE_MAGIC:
    raise ValueError(
        'Invalid class file header in {0}: {1!r}'.format(info.filename, header)
    )
  # Per JVM Spec §4.1, bytes 0..3 are 0xCAFEBABE, bytes 4..5 are
  # minor_version, and bytes 6..7 are the big-endian unsigned major_version.
  return struct.unpack('>H', header[6:8])[0]


def is_shaded_class(filename):
  # Ignore the shaded deps because we don't really control these classes.
  shaded_prefixes = [
      'dagger/spi/internal/shaded/',
  ]
  for shaded_prefix in shaded_prefixes:
    if filename.startswith(shaded_prefix):
      return True
  return False


if __name__ == '__main__':
  main(sys.argv)
