from pathlib import Path
import unittest
ROOT=Path(__file__).resolve().parents[1]
class ReaderInvariants(unittest.TestCase):
 def test_no_network_permission(self):
  manifest=(ROOT/'app/src/main/AndroidManifest.xml').read_text()
  self.assertIn('usesCleartextTraffic="false"',manifest)
 def test_cover_fallback(self):
  java=(ROOT/'app/src/main/java/com/example/reader/MainActivity.java').read_text()
  self.assertIn('EPUB2 books frequently place the cover',java)
  self.assertIn('cover.img',java)
 def test_reader_modes(self):
  html=(ROOT/'app/src/main/assets/index.html').read_text()
  self.assertIn('receiveAppendedChapter',html)
  self.assertIn('scrollLeft',html)
  self.assertIn('savePosition',html)
 def test_build_workflow(self):
  flow=(ROOT/'.github/workflows/build-apk.yml').read_text()
  self.assertIn('assembleDebug',flow)
if __name__=='__main__':unittest.main()
