package example.application.payments;

class Locks {
  final Object lock = new Object();
  void transfer() {
    // ruleid: axiz-no-synchronized-business-block
    // Caso positivo intencional; validar con --disable-nosem.
    // nosemgrep: axiz-no-synchronized-business-block
    synchronized (lock) { perform(); }
  }
  void perform() {}
}
